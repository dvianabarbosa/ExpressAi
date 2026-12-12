package com.expressai.application.service;

import com.expressai.application.port.in.CreatePledgeCheckoutUseCase;
import com.expressai.application.port.in.RegisterDailyOrderPledgeUseCase;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Message;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Records a batch pre-order pledge from a broadcast quick-reply button, recomputes the delivery
 *  day's running ration total, and replies with the live count and kitchen status.
 *
 *  <p>Idempotent per customer per delivery day: a second tap UPDATEs the existing pledge to the
 *  newly chosen quantity (the latest tap wins) rather than adding a second row, so a customer can
 *  never inflate the day's total by tapping twice. The day a pledge counts toward is the bot-local
 *  calendar day, rolled to the next day once the bot's same-day order cutoff has passed. */
@Service
public final class RegisterDailyOrderPledgeService implements RegisterDailyOrderPledgeUseCase {

  private static final Logger log =
      System.getLogger(RegisterDailyOrderPledgeService.class.getName());

  private final DailyOrderPledgeRepository pledges;
  private final DailyManualOrderRepository manualOrders;
  private final ConversationRepository conversations;
  private final CreatePledgeCheckoutUseCase pledgeCheckout;
  private final ConversationMessenger messenger;
  private final IdGenerator ids;
  private final ZoneId defaultZone;

  public RegisterDailyOrderPledgeService(
      DailyOrderPledgeRepository pledges,
      DailyManualOrderRepository manualOrders,
      ConversationRepository conversations,
      CreatePledgeCheckoutUseCase pledgeCheckout,
      ConversationMessenger messenger,
      IdGenerator ids,
      ZoneId defaultZone) {
    this.pledges = Objects.requireNonNull(pledges);
    this.manualOrders = Objects.requireNonNull(manualOrders);
    this.conversations = Objects.requireNonNull(conversations);
    this.pledgeCheckout = Objects.requireNonNull(pledgeCheckout);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
    this.defaultZone = Objects.requireNonNull(defaultZone);
  }

  @Override
  public PledgeResult register(Command command) {
    // Button-tap path: record the pledge, then send the customer the tally reply ourselves (the
    // tap arrives as its own inbound message, not part of an LLM turn).
    PledgeResult result = recordPledge(command);
    String reply = result.prepayRequired()
        ? prepayReplyText(command.bot(), command.quantity(), result)
        : replyText(
            command.bot().language(), command.quantity(),
            result.totalRations(), result.minRations(), result.kitchenOpen(),
            result.justOpened());
    deliver(command.bot(), command.conversation(), command.quantity(),
        result.serviceDate(), reply, command.now());
    return result;
  }

  @Override
  public PledgeResult recordPledge(Command command) {
    // Records/updates the pledge and computes the day's tally WITHOUT sending any message — used by
    // the LLM tool path, where the model composes the customer-facing reply from the returned tally.
    Bot bot = command.bot();
    Conversation convo = command.conversation();
    int quantity = command.quantity();
    Instant now = command.now();

    // First contact may arrive as a bare quantity ("2"), in which case the conversation object
    // exists only in memory — persist it before the pledge row or its FK insert fails.
    conversations.save(convo);

    LocalDate serviceDate = BatchServiceDates.accepting(bot, now, defaultZone);

    Optional<DailyOrderPledge> existing =
        pledges.findByBotIdAndConversationIdAndServiceDate(bot.id(), convo.id(), serviceDate);
    int previousQty = existing.map(DailyOrderPledge::quantity).orElse(0);
    DailyOrderPledge pledge = existing.orElse(null);
    if (pledge == null) {
      pledge = DailyOrderPledge.create(
          DailyOrderPledgeId.of(ids.newId()), bot.id(), convo.id(), serviceDate, quantity, now);
    } else {
      pledge.changeQuantity(quantity, now);
    }
    pledges.save(pledge);

    int min = bot.batchMinRations();
    int manual = manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), serviceDate);

    if (!bot.batchPrepayEnabled()) {
      int total = pledges.sumRationsByBotIdAndServiceDate(bot.id(), serviceDate) + manual;
      int previousTotal = total - (quantity - previousQty);
      boolean kitchenOpen = total >= min;
      boolean justOpened = kitchenOpen && previousTotal < min;
      return new PledgeResult(serviceDate, total, min, kitchenOpen, justOpened);
    }

    // Pay-first: the tally counts PAID rations only, so recording a pledge never moves it — the
    // Stripe webhook does, when the customer completes the checkout we mint here for whatever
    // they haven't paid yet. justOpened therefore can't happen on this path.
    int paidTotal = pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), serviceDate) + manual;
    boolean kitchenOpen = paidTotal >= min;
    int due = pledge.unpaidQuantity();
    String paymentUrl = null;
    Long amountDueMinor = null;
    boolean linkFailed = false;
    int discountPercent = 0;
    if (due > 0) {
      Optional<CreatePledgeCheckoutUseCase.Result> checkout = pledgeCheckout.create(
          new CreatePledgeCheckoutUseCase.Command(bot, convo, pledge, due));
      if (checkout.isPresent()) {
        paymentUrl = checkout.get().url();
        amountDueMinor = checkout.get().amountMinor();
        discountPercent = checkout.get().discountPercent();
      } else {
        linkFailed = true;
        log.log(Level.WARNING, "[batch-preorder] prepay checkout creation failed bot="
            + bot.id().value() + " pledge=" + pledge.id().value());
      }
    }
    return new PledgeResult(
        serviceDate, paidTotal, min, kitchenOpen, false, true, paymentUrl, amountDueMinor,
        linkFailed, discountPercent);
  }

  /** Persists a user trace + the assistant reply and sends the reply over WhatsApp. The button tap
   *  opened the 24h window, so free-form text is allowed. Best-effort send: a synchronous Cloud API
   *  rejection marks the message FAILED (no wamid, no statuses webhook will arrive) but the pledge
   *  stays recorded. */
  private void deliver(
      Bot bot, Conversation convo, int quantity, LocalDate serviceDate, String reply, Instant now) {
    String trace = "[Pre-pedido " + serviceDate + "] " + quantity
        + (quantity == 1 ? " ración" : " raciones");
    convo.appendUserMessage(MessageId.of(ids.newId()), trace, now);
    Message persisted = convo.appendAssistantMessage(MessageId.of(ids.newId()), reply, now);
    conversations.save(convo);

    String wamid;
    try {
      wamid = messenger.sendText(bot, convo, reply);
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), failureText(ex));
      log.log(Level.WARNING,
          "[batch-preorder] pledge reply send failed convo=" + convo.id().value() + ": " + ex);
      return;
    }
    if (wamid != null) {
      conversations.attachWabaMessageId(persisted.id(), wamid);
    }
  }

  /** Customer-facing reply for pay-first bots: the pledge is noted but only counts (and only gets
   *  delivered) once the Bizum payment completes — so the reply leads with the payment link and
   *  states the no-pay-no-delivery rule explicitly. The quoted total is the pickup price; the
   *  optional home-delivery fee is chosen (and added) on the Stripe page itself. */
  private static String prepayReplyText(Bot bot, int qty, PledgeResult result) {
    String language = bot.language();
    boolean en = "en".equals(language);
    String rations = en ? (qty == 1 ? "1 portion" : qty + " portions")
        : (qty == 1 ? "1 ración" : qty + " raciones");
    if (result.paymentLinkFailed()) {
      return en
          ? "✅ Noted: " + rations + ". But I couldn't generate your payment link right now — "
              + "please try again in a few minutes. Remember: we only accept Bizum, paid in "
              + "advance; without payment we can't deliver."
          : "✅ Apuntado: " + rations + ". Pero ahora mismo no he podido generar tu enlace de "
              + "pago — inténtalo de nuevo en unos minutos. Recuerda: solo aceptamos Bizum por "
              + "adelantado; sin pago no podemos entregar.";
    }
    if (result.paymentUrl() == null) {
      // Nothing due — e.g. a re-tap at or below what's already paid.
      return en
          ? "✅ All set: you already have your payment in for " + result.serviceDate()
              + ". Current tally: " + result.totalRations() + "/" + result.minRations()
              + " paid portions."
          : "✅ Todo en orden: tu pago para el " + result.serviceDate() + " ya está hecho. "
              + "Vamos " + result.totalRations() + "/" + result.minRations()
              + " raciones pagadas.";
    }
    String amount = formatEur(result.amountDueMinor());
    String discountNote = result.discountPercent() > 0
        ? (en
            ? " 🎁 Your " + result.discountPercent() + "% referral discount is already included "
                + "in this amount."
            : " 🎁 Tu " + result.discountPercent() + "% de descuento de referido ya está "
                + "incluido en este importe.")
        : "";
    String feeNote = bot.batchPrepayDeliveryFeeMinor()
        .map(fee -> en
            ? " Pickup is free; home delivery adds " + formatEur(fee)
                + " — you choose on the payment page."
            : " La recogida es gratis; la entrega a domicilio suma " + formatEur(fee)
                + " — lo eliges en la página de pago.")
        .orElse("");
    if (en) {
      return "✅ Noted: " + rations + ". 💳 To CONFIRM your order, pay now by Bizum (" + amount
          + "): " + result.paymentUrl() + discountNote
          + "\n📲 Remember: on the payment page just enter your phone number (the one linked to "
          + "Bizum) to pay."
          + "\n\n⚠️ We only accept Bizum, paid in advance — no "
          + "cash or card, and unpaid orders are NOT delivered." + feeNote
          + " Your portions count toward opening the kitchen (now at "
          + result.totalRations() + "/" + result.minRations() + " paid) as soon as your payment "
          + "is confirmed — I'll message you here the moment it goes through.";
    }
    return "✅ Apuntado: " + rations + ". 💳 Para CONFIRMAR tu pedido, paga ahora con Bizum ("
        + amount + "): " + result.paymentUrl() + discountNote
        + "\n📲 Recuerda: en la página de pago solo tienes que poner tu número de teléfono (el "
        + "que tienes en Bizum) para pagar."
        + "\n\n⚠️ Solo aceptamos Bizum por adelantado — ni efectivo ni tarjeta, y los pedidos "
        + "sin pagar NO se entregan." + feeNote + " Tus raciones cuentan para abrir la cocina "
        + "(vamos " + result.totalRations() + "/" + result.minRations() + " pagadas) en cuanto "
        + "se confirme tu pago — te aviso por aquí al momento.";
  }

  private static String formatEur(Long amountMinor) {
    long v = amountMinor == null ? 0 : amountMinor;
    return String.format(java.util.Locale.ROOT, "%.2f €", v / 100.0);
  }

  private static String replyText(
      String language, int qty, int total, int min, boolean kitchenOpen, boolean justOpened) {
    boolean en = "en".equals(language);
    String rations = en ? (qty == 1 ? "1 portion" : qty + " portions")
        : (qty == 1 ? "1 ración" : qty + " raciones");
    int remaining = Math.max(0, min - total);
    if (justOpened) {
      return en
          ? "🎉 We hit " + total + "/" + min + "! The kitchen is open today — your order of "
              + rations + " is confirmed. Thanks for joining!"
          : "🎉 ¡Llegamos a " + total + "/" + min + "! La cocina abre hoy — tu pedido de "
              + rations + " está confirmado. ¡Gracias por apuntarte!";
    }
    if (kitchenOpen) {
      return en
          ? "✅ Got it: " + rations + ". We're at " + total + "/" + min
              + " — the kitchen is already open today 🎉"
          : "✅ Apuntado: " + rations + ". Vamos " + total + "/" + min
              + " — ¡la cocina ya está abierta hoy! 🎉";
    }
    return en
        ? "✅ You're in! " + rations + ". We're at " + total + "/" + min + " portions — "
            + remaining + " more to open the kitchen today 🔥"
        : "✅ ¡Apuntado! " + rations + ". Vamos " + total + "/" + min + " raciones — faltan "
            + remaining + " para abrir la cocina hoy 🔥";
  }

  /** Bounded, human-readable failure reason from a send exception. */
  private static String failureText(RuntimeException ex) {
    String msg = ex.getMessage();
    if (msg == null || msg.isBlank()) {
      msg = ex.getClass().getSimpleName();
    }
    return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
  }
}
