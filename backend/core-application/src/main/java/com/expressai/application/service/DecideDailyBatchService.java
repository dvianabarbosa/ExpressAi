package com.expressai.application.service;

import com.expressai.application.port.in.DecideDailyBatchUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.MessageId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Applies the owner's cook-or-cancel verdict to a pay-first batch day that settled as
 *  decision-pending (minimum missed, money collected — see SettleDailyBatches).
 *
 *  <p>COOK: the batch opens below the minimum; paid pledgers get a "we're cooking anyway, your
 *  order is on its way" message and the money stays. CANCEL: every COMPLETED prepayment of the
 *  day is refunded in full through Stripe, then the customer is told the day is off and the
 *  refund is on its way. Refunds are per-payment best-effort — one Stripe failure must not block
 *  the other customers' refunds; failures are reported in the result so the owner can resolve
 *  them in the Stripe dashboard. */
@Service
public final class DecideDailyBatchService implements DecideDailyBatchUseCase {

  private static final Logger log = System.getLogger(DecideDailyBatchService.class.getName());

  private final BotRepository bots;
  private final DailyOrderBatchRepository batches;
  private final DailyOrderPledgeRepository pledges;
  private final PaymentRepository payments;
  private final StripeGateway stripe;
  private final ConversationRepository conversations;
  private final ConversationMessenger messenger;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;

  public DecideDailyBatchService(
      BotRepository bots,
      DailyOrderBatchRepository batches,
      DailyOrderPledgeRepository pledges,
      PaymentRepository payments,
      StripeGateway stripe,
      ConversationRepository conversations,
      ConversationMessenger messenger,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents) {
    this.bots = Objects.requireNonNull(bots);
    this.batches = Objects.requireNonNull(batches);
    this.pledges = Objects.requireNonNull(pledges);
    this.payments = Objects.requireNonNull(payments);
    this.stripe = Objects.requireNonNull(stripe);
    this.conversations = Objects.requireNonNull(conversations);
    this.messenger = Objects.requireNonNull(messenger);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.webhookEvents = Objects.requireNonNull(webhookEvents);
  }

  @Override
  public Result decide(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());

    DailyOrderBatch batch = batches
        .findByBotIdAndServiceDate(bot.id(), command.serviceDate())
        .orElseThrow(() -> new IllegalStateException(
            "no settled batch for " + command.serviceDate()));

    Instant now = clock.now();
    batch.decide(command.cook(), now); // throws when no decision is pending
    batches.save(batch);

    int notified = 0;
    int refundsIssued = 0;
    int refundsFailed = 0;
    for (DailyOrderPledge pledge : pledges.findByBotIdAndServiceDate(
        bot.id(), command.serviceDate())) {
      int refundedRations = 0;
      if (!command.cook() && pledge.paidQuantity() > 0) {
        int[] outcome = refundPledgePayments(pledge, now);
        refundsIssued += outcome[0];
        refundsFailed += outcome[1];
        refundedRations = outcome[1] == 0 ? pledge.paidQuantity() : 0;
      }
      String text = decisionText(
          bot.language(), command.cook(), batch.totalRations(), batch.minRations(), pledge,
          refundedRations);
      if (sendToPledger(bot, pledge, text, now)) {
        notified++;
      }
    }
    return new Result(command.cook(), notified, refundsIssued, refundsFailed);
  }

  /** Refunds every COMPLETED payment behind one pledge. Returns {issued, failed}. */
  private int[] refundPledgePayments(DailyOrderPledge pledge, Instant now) {
    int issued = 0;
    int failed = 0;
    for (Payment payment : payments.findCompletedByDailyOrderPledgeId(pledge.id())) {
      try {
        String intent = payment.stripePaymentIntentId().orElseThrow(
            () -> new IllegalStateException("completed payment without payment_intent"));
        stripe.refundPaymentIntent(payment.stripeAccountId(), intent);
        payment.markRefunded(now);
        payments.save(payment);
        webhookEvents.publish(
            payment.botId(), WebhookEventType.ORDER_CANCELLED, WebhookPayloads.order(payment));
        issued++;
      } catch (RuntimeException ex) {
        failed++;
        log.log(Level.WARNING, "[batch-decide] refund failed payment="
            + payment.id().value() + ": " + ex);
      }
    }
    return new int[] {issued, failed};
  }

  private boolean sendToPledger(Bot bot, DailyOrderPledge pledge, String text, Instant now) {
    Optional<Conversation> convoOpt = conversations.findById(pledge.conversationId());
    if (convoOpt.isEmpty()) {
      return false;
    }
    Conversation convo = convoOpt.get();
    if (!messenger.canSend(bot, convo)) {
      return false;
    }
    if (convo.isBotPaused()) {
      return false;
    }
    Message persisted = convo.appendAssistantMessage(
        MessageId.of(ids.newId()), text, now, com.expressai.domain.enums.MessageOrigin.BULK);
    conversations.save(convo);
    try {
      String wamid = messenger.sendText(bot, convo, text);
      if (wamid != null) {
        conversations.attachWabaMessageId(persisted.id(), wamid);
      }
      return true;
    } catch (RuntimeException ex) {
      conversations.markMessageFailed(persisted.id(), String.valueOf(ex.getMessage()));
      log.log(Level.WARNING,
          "[batch-decide] notify failed convo=" + convo.id().value() + ": " + ex);
      return false;
    }
  }

  /** Outcome message per pledger. COOK: paid orders are confirmed (kitchen opened below the
   *  minimum by the owner's choice), unpaid ones are not prepared. CANCEL: paid orders announce
   *  the refund (already issued — or, if a refund errored, a softer "will be returned" so we
   *  never claim money moved when it didn't); unpaid ones just hear the day is off. */
  private static String decisionText(
      String language, boolean cook, int total, int min, DailyOrderPledge pledge,
      int refundedRations) {
    boolean en = "en".equals(language);
    int paid = pledge.paidQuantity();
    String paidEn = paid == 1 ? "1 portion" : paid + " portions";
    String paidEs = paid == 1 ? "1 ración" : paid + " raciones";
    if (cook) {
      if (paid == 0) {
        return en
            ? "ℹ️ Good news — the kitchen IS cooking today even though we were short of the "
                + "minimum. But your order was never paid, so it will NOT be prepared or "
                + "delivered. We only accept Bizum paid in advance — next time pay the link and "
                + "you're in!"
            : "ℹ️ Buenas noticias — hoy la cocina SÍ cocina aunque no llegamos al mínimo. Pero tu "
                + "pedido no llegó a pagarse, así que NO se preparará ni se entregará. Solo "
                + "aceptamos Bizum por adelantado — ¡la próxima vez paga el enlace y listo!";
      }
      return en
          ? "🎉 Good news! We didn't reach the minimum (" + total + "/" + min + " paid portions), "
              + "but the kitchen decided to cook anyway — your paid order of " + paidEn
              + " is confirmed and on its way. Thank you!"
          : "🎉 ¡Buenas noticias! No llegamos al mínimo (" + total + "/" + min + " raciones "
              + "pagadas), pero la cocina ha decidido cocinar igualmente — tu pedido pagado de "
              + paidEs + " está confirmado y en marcha. ¡Gracias!";
    }
    if (paid == 0) {
      return en
          ? "😔 We didn't reach today's minimum (" + total + "/" + min + " paid portions), so "
              + "we're not cooking today. Thanks for joining — hope to see you tomorrow!"
          : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + " raciones pagadas), así que "
              + "no cocinamos hoy. ¡Gracias por apuntarte, te esperamos mañana!";
    }
    if (refundedRations > 0) {
      return en
          ? "😔 We didn't reach today's minimum (" + total + "/" + min + " paid portions), so "
              + "we're not cooking today. We've already issued the FULL Bizum refund of your "
              + "payment for " + paidEn + " — it should reach you within minutes. Thanks for "
              + "joining, hope to see you tomorrow!"
          : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + " raciones pagadas), así que "
              + "no cocinamos hoy. Ya hemos emitido la devolución ÍNTEGRA por Bizum de tu pago "
              + "de " + paidEs + " — te llegará en unos minutos. ¡Gracias por apuntarte, te "
              + "esperamos mañana!";
    }
    return en
        ? "😔 We didn't reach today's minimum (" + total + "/" + min + " paid portions), so "
            + "we're not cooking today. Your payment for " + paidEn + " will be refunded in "
            + "full shortly. Thanks for joining, hope to see you tomorrow!"
        : "😔 Hoy no llegamos al mínimo (" + total + "/" + min + " raciones pagadas), así que no "
            + "cocinamos hoy. Tu pago de " + paidEs + " se devolverá íntegro en breve. ¡Gracias "
            + "por apuntarte, te esperamos mañana!";
  }
}
