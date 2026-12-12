package com.expressai.application.service;

import com.expressai.application.port.in.CreateOrderCheckoutUseCase;
import com.expressai.application.port.in.PlaceVoiceOrderUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentItemRepository.PaymentItem;
import com.expressai.application.port.out.VoiceOrderRepository;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.VoiceOrder;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.VoiceOrderId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Closes an order the voice agent took over the phone. Delegates all pricing/stock/ownership
 * enforcement to {@link CreateOrderCheckoutUseCase} — this class never touches a price — and
 * hands the resulting payment link to the customer's WhatsApp thread itself rather than
 * returning it, which is the whole point: see {@link PlaceVoiceOrderUseCase}'s class javadoc.
 *
 * <p>Guards, all checked before Stripe is ever touched, in order: the order shape (lines,
 * delivery address), vacation, whether this conversation can even be messaged (a payment link
 * that can never reach the customer must never be minted — see {@link ConversationMessenger}),
 * and finally the {@code clientOrderId} idempotency claim (see {@link VoiceOrder}'s class
 * javadoc for why claiming happens before Stripe rather than after).
 *
 * <p><b>The claim's failure handling is split at the checkout boundary.</b> Before
 * {@link CreateOrderCheckoutUseCase#createDetailed} succeeds, nothing external has happened, so
 * any failure releases the claim (a legitimate retry must not be permanently blocked by one
 * refused attempt). Once it has succeeded, a real Stripe checkout and a real {@code Payment} row
 * exist — the claim is <b>never</b> released again, no matter what fails afterwards. Releasing it
 * there would let a retry re-run the checkout and mint a second one, on a system with no refund
 * capability. The remaining steps (pricing the spoken total, the WhatsApp send, the owner-facing
 * conversation summary) either degrade gracefully (WhatsApp send, conversation summary — logged
 * and swallowed, since the customer may already have the link) or are allowed to propagate with
 * the claim left incomplete, which a later retry safely refuses via the in-flight branch below —
 * a stuck key beats a duplicate charge.
 *
 * <p>{@code totalMinor}/{@code currency} for the spoken-safe result are read back from
 * {@link PaymentItemRepository}'s snapshot of what {@link CreateOrderCheckoutUseCase} actually
 * priced and persisted, not recomputed here — a second price lookup in this layer would be a
 * second place for the "the agent never supplies a price" rule to be quietly broken — plus the
 * bot's delivery fee for a DELIVERY order, which {@code CreateOrderCheckoutService} offers as a
 * Stripe shipping option rather than a line item, so it never appears in that snapshot.
 */
@Service
public final class PlaceVoiceOrderService implements PlaceVoiceOrderUseCase {

  private static final System.Logger log =
      System.getLogger(PlaceVoiceOrderService.class.getName());

  /** How long an in-flight (claimed-but-not-completed) reservation is trusted to still be owned
   *  by a live request before it's treated as abandoned and safe to reclaim. Set well above the
   *  worst-case time the post-claim work below should ever take under normal conditions — a WABA
   *  send times out at 15s (see {@code WabaClientConfig}) and minting a Stripe Checkout Session is
   *  one synchronous API call — while staying short enough that a customer who calls back a few
   *  minutes later over a genuinely stuck order isn't blocked for long. A reservation that
   *  outlives this window without completing means the owning request crashed, not that it's
   *  merely slow; "forever" (no reclaim at all) would turn one transient crash into a permanently
   *  dead {@code clientOrderId}. */
  static final Duration STALE_RESERVATION_WINDOW = Duration.ofMinutes(2);

  /** How far back the content-fingerprint replay guard looks for the same order on the same
   *  conversation.
   *
   *  <p>{@code clientOrderId} covers a retry of one attempt. It cannot cover the other duplicate
   *  shape this channel produces: the agent waits {@code PAYMENT_WAIT_SECONDS} (120s) for payment,
   *  gives up, tells the caller it did not go through, and — if the caller asks again — re-places
   *  the identical order under a brand-new key. Nothing links the two, so without this guard that
   *  is a second Stripe checkout and a second payment link for one order, on a system with no
   *  refund capability.
   *
   *  <p>Sized to cover that whole sequence (120s poll + the conversation around it) and no more.
   *  The accepted cost: a caller who genuinely wants a second, byte-identical order — same items,
   *  same quantities, same fulfilment, same note — within this window gets the first order back
   *  instead of a second checkout. That is a worse conversation; a duplicate charge is an
   *  unrecoverable one, and this channel has no refund tool by design. Two of the same dish is
   *  normally a quantity, not a second order. */
  static final Duration DUPLICATE_ORDER_WINDOW = Duration.ofMinutes(5);

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final CreateOrderCheckoutUseCase createCheckout;
  private final PaymentItemRepository paymentItems;
  private final VoiceOrderRepository voiceOrders;
  private final ConversationMessenger messenger;
  private final IdGenerator ids;
  private final Clock clock;

  public PlaceVoiceOrderService(
      ConversationRepository conversations,
      BotRepository bots,
      CreateOrderCheckoutUseCase createCheckout,
      PaymentItemRepository paymentItems,
      VoiceOrderRepository voiceOrders,
      ConversationMessenger messenger,
      IdGenerator ids,
      Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.createCheckout = Objects.requireNonNull(createCheckout, "createCheckout");
    this.paymentItems = Objects.requireNonNull(paymentItems, "paymentItems");
    this.voiceOrders = Objects.requireNonNull(voiceOrders, "voiceOrders");
    this.messenger = Objects.requireNonNull(messenger, "messenger");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public VoiceOrderPlaced place(Command command) {
    Objects.requireNonNull(command, "command");
    if (command.lines() == null || command.lines().isEmpty()) {
      throw new IllegalArgumentException("no lines");
    }
    if (command.fulfilment().mode() == Mode.DELIVERY
        && (command.fulfilment().address() == null || command.fulfilment().address().isBlank())) {
      throw new IllegalArgumentException("delivery requires an address");
    }

    Instant now = clock.now();

    // Fast path: the overwhelmingly common retry shape — a network timeout, an agent-side
    // reconnect mid-call — arrives after the original attempt already finished. No repository
    // write, no Stripe call, no WhatsApp send; just replay what was already decided.
    Optional<VoiceOrder> existing = voiceOrders.findByClientOrderId(command.clientOrderId());
    if (existing.isPresent()) {
      VoiceOrder found = existing.get();
      // The key is the only thing a replay is recognised by, so a "replay" that actually claims a
      // different conversation is not trusted silently — see requireSameConversation.
      requireSameConversation(found, command);
      if (found.isComplete()) {
        return resultOf(found);
      }
      if (!isAbandoned(found, now)) {
        throw new IllegalStateException(
            "order " + command.clientOrderId() + " is already being placed");
      }
      // Abandoned: the owning attempt crashed (or otherwise never came back) without completing
      // or releasing its own claim — see STALE_RESERVATION_WINDOW's javadoc. Release it and fall
      // through to a fresh attempt below; the unique constraint on client_order_id still protects
      // against two reclaimers racing each other.
      voiceOrders.delete(command.clientOrderId());
    }

    Conversation conversation = conversations.findById(ConversationId.of(command.conversationId()))
        .orElseThrow(() -> new IllegalArgumentException(
            "unknown conversation " + command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new IllegalStateException("bot missing for conversation"));

    // Deterministic, before Stripe is ever touched: a closed kitchen never takes money, and this
    // must not depend on whatever CreateOrderCheckoutUseCase happens to check.
    if (bot.onVacationAt(now)) {
      throw new IllegalStateException("bot is on vacation");
    }
    // The payment URL deliberately never returns to the agent (see the class javadoc) — the
    // customer's own WhatsApp thread is the ONLY way they will ever see it. A bot that cannot
    // message this conversation must not be allowed to mint a checkout nobody can pay: that would
    // leave a valid Payment row and a link that reaches no one, indistinguishable from a blip that
    // might resolve. Checked here, before Stripe, for the same reason vacation is.
    if (!messenger.canSend(bot, conversation)) {
      throw new IllegalStateException("bot cannot message this conversation");
    }
    // The binding check above only says we have somewhere to send. Whether Meta will accept a
    // free-form send is a separate fact, and every other business-initiated send in this codebase
    // checks it (SendDailyRemindersService, SendAppointmentRemindersService, SendReferralKitService,
    // SendApiMessageService). It is checked here too, before Stripe, rather than assumed: an
    // inbound WhatsApp call does open the 24h window — Meta's Calling API pricing documentation
    // says the window "starts or refreshes ... when a WhatsApp user calls you, regardless of if
    // you accept the call or not" — but that only holds because BuildVoiceSessionContextService
    // records the call via Conversation#recordInboundCall when the call begins. Relying on it
    // implicitly would mean a checkout minted for a link Meta rejects, with no refund path.
    if (!conversation.withinServiceWindow(now)) {
      throw new IllegalStateException("outside the 24h customer service window");
    }

    // The clientOrderId fast path above catches a retry of ONE attempt. This catches the other
    // duplicate shape: the agent gave up on an order it believes failed and re-placed it under a
    // brand-new key. See DUPLICATE_ORDER_WINDOW.
    String fingerprint = fingerprintOf(command);
    Optional<VoiceOrder> replay = voiceOrders.findRecentDuplicate(
        conversation.id(), fingerprint, now.minus(DUPLICATE_ORDER_WINDOW));
    if (replay.isPresent() && replay.get().isComplete()) {
      log.log(System.Logger.Level.INFO,
          "voice order replay suppressed for conversation=" + conversation.id().value()
              + ", returning existing order " + replay.get().clientOrderId());
      return resultOf(replay.get());
    }

    // Claim the idempotency key before Stripe is touched: a losing concurrent claim recovers by
    // re-reading the winner's row rather than proceeding to mint its own checkout — see
    // VoiceOrderRepository#insert and VoiceOrder's class javadoc.
    VoiceOrder reservation = VoiceOrder.reserve(
        VoiceOrderId.of(ids.newId()), command.clientOrderId(), conversation.id(), fingerprint, now);
    try {
      voiceOrders.insert(reservation);
    } catch (RuntimeException raceLoss) {
      VoiceOrder winner = voiceOrders.findByClientOrderId(command.clientOrderId())
          .orElseThrow(() -> raceLoss);
      return resultOf(winner);
    }

    CreateOrderCheckoutUseCase.Checkout checkout;
    try {
      List<CreateOrderCheckoutUseCase.Item> items = command.lines().stream()
          .map(l -> new CreateOrderCheckoutUseCase.Item(l.sellableId(), l.quantity()))
          .toList();
      // The fulfilment mode agreed on the call is passed through so the Stripe page offers exactly
      // the option the agent quoted aloud — see CreateOrderCheckoutUseCase.Command's javadoc. With
      // it left open, a DELIVERY order could be paid without the fee and a PICKUP order with it.
      checkout = createCheckout
          .createDetailed(new CreateOrderCheckoutUseCase.Command(
              bot.id(), conversation.id(), items, checkoutFulfilment(command)))
          .orElseThrow(() -> new IllegalStateException("checkout refused"));
    } catch (RuntimeException beforeMoneyMoved) {
      // Nothing external has happened yet: CreateOrderCheckoutUseCase only ever persists a
      // Payment row immediately before returning a present Optional (a refusal or gateway failure
      // returns empty without saving anything — see CreateOrderCheckoutService), so the claim is
      // safe to release. A legitimate retry must not be permanently blocked by one refused
      // attempt.
      voiceOrders.delete(command.clientOrderId());
      throw beforeMoneyMoved;
    }

    // From here on a real Stripe checkout AND a real Payment row exist — see the class javadoc
    // for why the reservation is never released again below, no matter what fails.
    List<PaymentItem> snapshot = paymentItems.findByPaymentId(checkout.paymentId());
    long itemsTotalMinor = snapshot.stream()
        .mapToLong(i -> i.unitAmountMinor() * i.quantity())
        .sum();
    String currency = snapshot.isEmpty() ? null : snapshot.get(0).currency();
    // CreateOrderCheckoutService offers the bot's configured delivery fee as a Stripe shipping
    // option, not a PaymentItem — so it never shows up in the snapshot above. Fold it in here
    // for a DELIVERY order, or the number spoken and written to WhatsApp understates what
    // Stripe actually charges.
    long deliveryFeeMinor = command.fulfilment().mode() == Mode.DELIVERY
        ? bot.batchPrepayDeliveryFeeMinor().orElse(0L)
        : 0L;
    long totalMinor = itemsTotalMinor + deliveryFeeMinor;
    int itemCount = command.lines().stream().mapToInt(l -> (int) l.quantity()).sum();

    boolean sent = sendLink(bot, conversation, checkout.url(), command, totalMinor, currency);
    appendOrderSummary(conversation, command, snapshot, totalMinor, currency, deliveryFeeMinor);

    String paymentId = checkout.paymentId().value();
    reservation.complete(paymentId, itemCount, totalMinor, currency, sent, now);
    voiceOrders.update(reservation);

    return new VoiceOrderPlaced(paymentId, itemCount, totalMinor, currency, sent);
  }

  private static boolean isAbandoned(VoiceOrder order, Instant now) {
    return order.createdAt().isBefore(now.minus(STALE_RESERVATION_WINDOW));
  }

  private static CreateOrderCheckoutUseCase.Fulfilment checkoutFulfilment(Command command) {
    return command.fulfilment().mode() == Mode.DELIVERY
        ? CreateOrderCheckoutUseCase.Fulfilment.DELIVERY
        : CreateOrderCheckoutUseCase.Fulfilment.PICKUP;
  }

  /** {@code clientOrderId} is the only thing a replay is recognised by, so a "replay" that
   *  actually carries a different {@code conversationId} must not be silently accepted as the same
   *  order — that would hand one caller another caller's order details (payment id, item count,
   *  total) and let them poll it to "paid". Mirrors
   *  {@code RecordVoiceCallService#requireSameConversation} exactly, including rejecting loudly
   *  rather than ignoring: a mismatch is a data-integrity concern, not a benign retry.
   *
   *  <p>{@code context.place_order}'s docstring has promised this since the tool was written; it
   *  was documented and never implemented. */
  private static void requireSameConversation(VoiceOrder recorded, Command command) {
    if (!recorded.conversationId().value().equals(command.conversationId())) {
      throw new IllegalArgumentException(
          "clientOrderId " + command.clientOrderId() + " is already claimed by conversation "
              + recorded.conversationId().value() + ", not " + command.conversationId());
    }
  }

  /** A stable digest of <em>what</em> was ordered: the lines (order-insensitive), the fulfilment
   *  mode and address, and the note. Two requests with the same fingerprint on the same
   *  conversation are the same order, whatever keys they carry. Hashed rather than stored verbatim
   *  so a delivery address never lands in a second column. */
  static String fingerprintOf(Command command) {
    String canonical = command.lines().stream()
        .map(l -> l.sellableId() + "x" + l.quantity())
        .sorted()
        .reduce((a, b) -> a + "|" + b)
        .orElse("")
        + "#" + command.fulfilment().mode()
        + "#" + normalize(command.fulfilment().address())
        + "#" + normalize(command.note());
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(canonical.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 unavailable", impossible);
    }
  }

  private static String normalize(String value) {
    return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
  }

  private static VoiceOrderPlaced resultOf(VoiceOrder order) {
    if (!order.isComplete()) {
      // Still within the trusted window (see STALE_RESERVATION_WINDOW) — the owning request is
      // presumed still in flight. Refuse rather than race it or fabricate a result — every
      // ambiguous state resolves to "not paid, not confirmed" — and let the agent's own retry
      // logic try again shortly.
      throw new IllegalStateException(
          "order " + order.clientOrderId() + " is already being placed");
    }
    return new VoiceOrderPlaced(
        order.paymentId().orElseThrow(), order.itemCount().orElseThrow(),
        order.totalMinor().orElseThrow(), order.currency().orElse(null),
        order.sentToWhatsapp().orElseThrow());
  }

  /** The link plus the fulfilment mode and, for delivery, the address — Stripe's checkout page
   *  shows the line items but never the delivery address, so this message is the customer's only
   *  chance to catch a mis-heard street on screen before the food goes out. By the time this runs,
   *  {@link ConversationMessenger#canSend} has already confirmed the bot can message this
   *  conversation, so a failure here is a genuine transient send failure, not a config gap — and,
   *  by the time this runs, the Stripe checkout has already succeeded, so a failure here must
   *  degrade to {@code sentToWhatsapp=false} rather than fail the call or release the claim. */
  private boolean sendLink(
      Bot bot, Conversation conversation, String url, Command command, long totalMinor,
      String currency) {
    try {
      String text = "Tu pedido está listo, aquí tienes el enlace de pago: " + url + "\n\n"
          + fulfilmentLine(command.fulfilment())
          + noteLine(command.note())
          + "\nTotal: " + formatAmount(totalMinor, currency);
      messenger.sendText(bot, conversation, text);
      return true;
    } catch (RuntimeException sendFailure) {
      // Deliberately logs only the exception's class, never sendFailure itself: the text we just
      // tried to send carries the payment link, and WabaWhatsappGateway's failures surface as
      // RestClient exceptions whose message can embed the Graph API's response body — which, for
      // some validation failures, echoes back the field that was rejected. Logging the exception
      // object risks writing the very URL this design keeps out of every other surface.
      log.log(System.Logger.Level.WARNING,
          "voice order checkout link failed to send, conversation="
              + conversation.id().value() + ": " + sendFailure.getClass().getName());
      return false;
    }
  }

  private static String fulfilmentLine(Fulfilment fulfilment) {
    return fulfilment.mode() == Mode.DELIVERY
        ? "Entrega a: " + fulfilment.address()
        : "Recogida en el local";
  }

  /** The caller's own instruction ("sin cebolla"), which the agent read back as confirmed. It is
   *  validated and carried all the way here, so it must land somewhere a human acts on: the
   *  customer's own message (so a mis-heard instruction is visible on screen next to the address,
   *  the same reasoning that put the address there) and the owner's thread bubble (the only place
   *  the kitchen ever sees a voice order). Blank/absent renders nothing at all. */
  private static String noteLine(String note) {
    return note == null || note.isBlank() ? "" : "\nNota: " + note.trim();
  }

  /** Appends an assistant bubble to the conversation so a voice order shows up in the owner's
   *  WhatsApp thread the same way a chat order does — otherwise a phone order leaves no trace an
   *  owner reading WhatsApp would ever see. Best-effort, like {@link #sendLink}: by the time this
   *  runs the Stripe checkout and Payment already exist, so a transient failure here (e.g. a DB
   *  blip on {@code conversations.save}) must not fail the customer-facing call — the owner
   *  simply won't see this particular bubble promptly. */
  private void appendOrderSummary(
      Conversation conversation, Command command, List<PaymentItem> snapshot, long totalMinor,
      String currency, long deliveryFeeMinor) {
    try {
      StringBuilder summary = new StringBuilder("📞🛒 Pedido por voz\n");
      if (snapshot.isEmpty()) {
        // Should not happen once createCheckout succeeds, but the bubble must never crash on it.
        for (Line line : command.lines()) {
          summary.append("• ").append(line.quantity()).append("x ").append(line.sellableId()).append('\n');
        }
      } else {
        for (PaymentItem item : snapshot) {
          summary.append("• ").append(item.quantity()).append("x ").append(item.nameSnapshot())
              .append('\n');
        }
      }
      if (deliveryFeeMinor > 0) {
        summary.append("Envío: ").append(formatAmount(deliveryFeeMinor, currency)).append('\n');
      }
      summary.append("Total: ").append(formatAmount(totalMinor, currency)).append('\n');
      summary.append(fulfilmentLine(command.fulfilment()));
      summary.append(noteLine(command.note()));

      conversation.appendAssistantMessage(MessageId.of(ids.newId()), summary.toString(), clock.now());
      conversations.save(conversation);
    } catch (RuntimeException summaryFailure) {
      log.log(System.Logger.Level.WARNING,
          "voice order summary failed to append, conversation="
              + conversation.id().value() + ": " + summaryFailure.getClass().getName());
    }
  }

  private static String formatAmount(long amountMinor, String currency) {
    String symbol = currency == null || "EUR".equalsIgnoreCase(currency) ? "€" : currency.toUpperCase(Locale.ROOT);
    return String.format(Locale.ROOT, "%.2f %s", amountMinor / 100.0, symbol);
  }
}
