package com.expressai.application.service;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.i18n.BotMessages;
import com.expressai.application.port.in.CreatePledgeCheckoutUseCase;
import com.expressai.application.port.in.HandleStripeWebhookEventUseCase;
import com.expressai.application.port.in.MarkReferralOrderCompletedUseCase;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.MetaCatalogGateway;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.StripeEvent;
import com.expressai.application.port.out.StripeWebhookEventRepository;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.ConversationMessenger;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotAsset;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.PaymentId;
import com.expressai.domain.id.StripeAccountId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Handles a Stripe webhook delivery end-to-end. Two event types matter today:
 *
 * <ul>
 *   <li>{@code checkout.session.completed} — flip the {@link Payment} row to COMPLETED, append a
 *       success assistant message to the originating conversation, and send the same text to the
 *       user over WhatsApp. {@code client_reference_id} (mirrored from our {@link PaymentId})
 *       carries the binding.
 *   <li>{@code account.application.deauthorized} — mark the operator's
 *       {@link StripeConnectedAccount} as deauthorized so the system refuses new payment attempts
 *       until the operator re-connects.
 * </ul>
 *
 * <p>Other event types are accepted (so Stripe stops retrying) but otherwise ignored. The
 * idempotency log keyed on Stripe's event id makes redelivery a no-op.
 */
@Service
public final class HandleStripeWebhookEventService implements HandleStripeWebhookEventUseCase {

  private static final System.Logger log =
      System.getLogger(HandleStripeWebhookEventService.class.getName());

  private static final String EVENT_CHECKOUT_COMPLETED = "checkout.session.completed";
  private static final String EVENT_ACCOUNT_DEAUTHORIZED = "account.application.deauthorized";

  private final StripeGateway gateway;
  private final StripeWebhookEventRepository events;
  private final PaymentRepository payments;
  private final PaymentItemRepository paymentItems;
  private final BotRepository bots;
  private final BotAssetRepository assets;
  private final BotCatalogProducts catalogProducts;
  private final ConversationRepository conversations;
  private final StripeConnectedAccountRepository accounts;
  private final DailyOrderPledgeRepository pledges;
  private final DailyManualOrderRepository manualOrders;
  private final MetaCatalogGateway meta;
  private final ConversationMessenger messenger;
  private final IntegrationRepository integrations;
  private final MailGateway mail;
  private final GoogleOAuthClient googleOAuthClient;
  private final MarkReferralOrderCompletedUseCase referralReward;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;

  public HandleStripeWebhookEventService(
      StripeGateway gateway,
      StripeWebhookEventRepository events,
      PaymentRepository payments,
      PaymentItemRepository paymentItems,
      BotRepository bots,
      BotAssetRepository assets,
      BotCatalogProducts catalogProducts,
      ConversationRepository conversations,
      StripeConnectedAccountRepository accounts,
      DailyOrderPledgeRepository pledges,
      DailyManualOrderRepository manualOrders,
      MetaCatalogGateway meta,
      ConversationMessenger messenger,
      IntegrationRepository integrations,
      MailGateway mail,
      GoogleOAuthClient googleOAuthClient,
      MarkReferralOrderCompletedUseCase referralReward,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents) {
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.events = Objects.requireNonNull(events, "events");
    this.payments = Objects.requireNonNull(payments, "payments");
    this.paymentItems = Objects.requireNonNull(paymentItems, "paymentItems");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.assets = Objects.requireNonNull(assets, "assets");
    this.catalogProducts = Objects.requireNonNull(catalogProducts, "catalogProducts");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.accounts = Objects.requireNonNull(accounts, "accounts");
    this.pledges = Objects.requireNonNull(pledges, "pledges");
    this.manualOrders = Objects.requireNonNull(manualOrders, "manualOrders");
    this.meta = Objects.requireNonNull(meta, "meta");
    this.messenger = Objects.requireNonNull(messenger, "messenger");
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.mail = Objects.requireNonNull(mail, "mail");
    this.googleOAuthClient = Objects.requireNonNull(googleOAuthClient, "googleOAuthClient");
    this.referralReward = Objects.requireNonNull(referralReward, "referralReward");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
  }

  @Override
  public Outcome handle(String rawBody, String signatureHeader) {
    Optional<StripeEvent> verified = gateway.verifyAndParseWebhook(rawBody, signatureHeader);
    if (verified.isEmpty()) {
      return Outcome.REJECTED;
    }
    StripeEvent event = verified.get();
    Instant now = clock.now();
    if (!events.recordReceived(event.id(), event.type(), now)) {
      // Duplicate delivery — Stripe retried after a prior 2xx slipped through; nothing to do.
      return Outcome.ACCEPTED;
    }
    try {
      switch (event.type()) {
        case EVENT_CHECKOUT_COMPLETED -> handleCheckoutCompleted(event, now);
        case EVENT_ACCOUNT_DEAUTHORIZED -> handleAccountDeauthorized(event, now);
        default -> {
          // ignored — accepted+logged so Stripe stops retrying
        }
      }
      events.markProcessed(event.id(), clock.now());
    } catch (RuntimeException e) {
      // Leave processed_at null so an operator can inspect the unprocessed row; still ACCEPTED so
      // Stripe stops retrying (the alternative — letting Stripe hammer us — is worse than a
      // single failed-handler row).
    }
    return Outcome.ACCEPTED;
  }

  // ── checkout.session.completed ────────────────────────────────────────────

  private void handleCheckoutCompleted(StripeEvent event, Instant now) {
    Map<String, Object> data = event.data();
    String clientReferenceId = asString(data.get("client_reference_id"));
    if (clientReferenceId == null) {
      return;
    }
    Optional<Payment> paymentOpt = payments.findById(PaymentId.of(clientReferenceId));
    if (paymentOpt.isEmpty()) {
      return;
    }
    Payment payment = paymentOpt.get();
    String sessionId = asString(data.get("id"));
    String paymentIntentId = paymentIntentIdFromData(data.get("payment_intent"));
    Long amountMinor = asLong(data.get("amount_total"));
    String currency = asString(data.get("currency"));

    payment.markCompleted(
        sessionId == null ? "" : sessionId,
        paymentIntentId == null ? "" : paymentIntentId,
        amountMinor,
        currency,
        now);
    payments.save(payment);
    webhookEvents.publish(
        payment.botId(), WebhookEventType.ORDER_PAID, WebhookPayloads.order(payment));

    // Close the referral loop if this customer (the referee) was invited: record their discount as
    // applied, complete the referral and reward the referrer. Idempotent and a no-op when there is
    // no referral. Best-effort — failure here must not abort the payment-completion handling.
    try {
      referralReward.onOrderCompleted(payment.botId(), payment.conversationId(), now);
    } catch (RuntimeException ignored) {
      // The payment is already COMPLETED; an operator can reconcile the referral from the dashboard.
    }

    // Decrement stock on every tracked catalog item in the cart. Best-effort: if a catalog item
    // was deleted between checkout and payment-completion, skip it. Underflow is the operator's
    // fault (race we documented when shipping); we clamp at 0 and push out-of-stock anyway so
    // the catalog reflects reality.
    decrementStockForCompletedPayment(payment.id());

    // Pay-first batch pledge: the session metadata carries the pledge binding. Mark the rations
    // PAID before any messaging — the money is in even if the WhatsApp ack below can't be sent.
    Map<String, Object> metadata = metadataOf(data);
    Optional<PledgePaymentOutcome> pledgeOutcome = applyPledgePrepayment(metadata, now);

    // Best-effort acknowledgement on the conversation's own channel (WhatsApp or Instagram).
    // A missing bot / channel binding / conversation is surprising but not fatal: the payment is
    // already recorded as COMPLETED, the operator can see it in the dashboard.
    Optional<Bot> botOpt = bots.findById(payment.botId());
    Optional<Conversation> convOpt = conversations.findById(payment.conversationId());
    if (botOpt.isEmpty() || convOpt.isEmpty()) {
      return;
    }
    Bot bot = botOpt.get();
    if (!messenger.canSend(bot, convOpt.get())) {
      return;
    }

    String message;
    if (pledgeOutcome.isPresent()) {
      PledgePaymentOutcome o = pledgeOutcome.get();
      int manual = manualOrders.sumRationsByBotIdAndServiceDate(
          bot.id(), o.pledge().serviceDate());
      int paidTotal = pledges.sumPaidRationsByBotIdAndServiceDate(
          bot.id(), o.pledge().serviceDate()) + manual;
      int min = bot.batchMinRations();
      boolean kitchenOpen = paidTotal >= min;
      boolean justOpened = kitchenOpen && (paidTotal - o.rations()) < min;
      message = BotMessages.pledgePaymentConfirmed(
          bot.language(), o.rations(), o.pledge().serviceDate().toString(), paidTotal, min,
          kitchenOpen, justOpened, deliverySelected(data),
          bot.batchPickupAddress().orElse(null), amountMinor, currency);
    } else {
      String reference =
          payment
              .botAssetId()
              .flatMap(assets::findById)
              .map(BotAsset::name)
              .orElse(null);
      message = BotMessages.paymentReceived(
          bot.language(), reference, deliverySelected(data),
          bot.batchPickupAddress().orElse(null), amountMinor, currency);
    }

    Conversation conversation = convOpt.get();
    conversation.appendAssistantMessage(MessageId.of(ids.newId()), message, now);
    conversations.save(conversation);
    messenger.sendText(bot, conversation, message);

    // Notify the business owner by email too. Pay-first orders complete here in the webhook, not
    // in the chat, so the conversational order-confirmation email never fires for them — without
    // this the owner gets no email at all. Best-effort: the payment is already COMPLETED and the
    // customer already acknowledged, so a missing Gmail integration or a send failure must not
    // break the webhook.
    notifyOwnerByEmail(bot, conversation, payment, amountMinor, currency, pledgeOutcome, now);
  }

  /** Sends the "new paid order" notification to the bot's configured {@code notificationEmail}
   *  using the owner's connected Gmail grant. No-op when the bot has no notification address or no
   *  enabled Gmail integration; swallows send/refresh failures (the order is already recorded). */
  private void notifyOwnerByEmail(
      Bot bot, Conversation conversation, Payment payment, Long amountMinor, String currency,
      Optional<PledgePaymentOutcome> pledgeOutcome, Instant now) {
    Optional<Email> recipient = bot.notificationEmail();
    if (recipient.isEmpty()) {
      return;
    }
    Optional<Integration> gmail = integrations.findByBotId(bot.id()).stream()
        .filter(i -> i.type() == IntegrationType.GMAIL && i.isEnabled())
        .findFirst();
    if (gmail.isEmpty()) {
      return;
    }
    String subject = "Nuevo pedido pagado por WhatsApp";
    String body = buildOwnerNotificationBody(conversation, payment, amountMinor, currency,
        pledgeOutcome);
    try {
      String token = accessToken(gmail.get(), now);
      mail.sendEmail(token, recipient.get(), subject, body);
    } catch (RuntimeException ignored) {
      // Gmail revoked/expired or the API rejected the send. The operator can still see the paid
      // order in the dashboard; an alert email is not worth failing the webhook over.
    }
  }

  private String buildOwnerNotificationBody(
      Conversation conversation, Payment payment, Long amountMinor, String currency,
      Optional<PledgePaymentOutcome> pledgeOutcome) {
    StringBuilder body = new StringBuilder("Nuevo pedido pagado por WhatsApp.\n\n");
    body.append("Cliente (WhatsApp): ").append(conversation.jid().value()).append('\n');
    if (amountMinor != null && currency != null) {
      body.append("Total pagado: ").append(formatMoney(amountMinor, currency)).append('\n');
    }
    if (pledgeOutcome.isPresent()) {
      PledgePaymentOutcome o = pledgeOutcome.get();
      body.append("Raciones: ").append(o.rations())
          .append(" para el ").append(o.pledge().serviceDate()).append('\n');
    }
    List<PaymentItemRepository.PaymentItem> items = paymentItems.findByPaymentId(payment.id());
    if (!items.isEmpty()) {
      body.append("\nDetalle del pedido:\n");
      for (PaymentItemRepository.PaymentItem item : items) {
        body.append("- ").append(item.nameSnapshot())
            .append(" x").append(item.quantity()).append('\n');
      }
    }
    return body.toString();
  }

  private String accessToken(Integration integration, Instant now) {
    Integration.OAuthTokens tokens = integration.tokens().orElseThrow();
    if (tokens.isExpiredAt(now)) {
      Integration.OAuthTokens refreshed = googleOAuthClient.refresh(tokens);
      integration.connect(refreshed);
      integrations.save(integration);
      return refreshed.accessToken();
    }
    return tokens.accessToken();
  }

  /** Formats a minor-unit amount with a currency symbol for the common cases and the ISO code
   *  otherwise — mirrors the receipt formatting the customer sees. */
  private static String formatMoney(long amountMinor, String currency) {
    String iso = currency.toUpperCase(java.util.Locale.ROOT);
    String amount = String.format(java.util.Locale.ROOT, "%.2f", amountMinor / 100.0);
    return switch (iso) {
      case "EUR" -> amount + " €";
      case "USD" -> "$" + amount;
      case "GBP" -> "£" + amount;
      default -> amount + " " + iso;
    };
  }

  private record PledgePaymentOutcome(DailyOrderPledge pledge, int rations) {}

  /** When the completed session was a batch-pledge prepayment, applies the paid rations to the
   *  pledge and returns it; empty for every other checkout (or when the pledge row is gone —
   *  then the generic payment ack still goes out). */
  private Optional<PledgePaymentOutcome> applyPledgePrepayment(
      Map<String, Object> metadata, Instant now) {
    if (!CreatePledgeCheckoutUseCase.PURPOSE_BATCH_PLEDGE.equals(
        asString(metadata.get(CreatePledgeCheckoutUseCase.METADATA_PURPOSE)))) {
      return Optional.empty();
    }
    String pledgeId = asString(metadata.get(CreatePledgeCheckoutUseCase.METADATA_PLEDGE_ID));
    Long rations = asLong(metadata.get(CreatePledgeCheckoutUseCase.METADATA_PLEDGE_RATIONS));
    if (pledgeId == null || rations == null || rations < 1) {
      return Optional.empty();
    }
    Optional<DailyOrderPledge> pledgeOpt = pledges.findById(DailyOrderPledgeId.of(pledgeId));
    if (pledgeOpt.isEmpty()) {
      return Optional.empty();
    }
    DailyOrderPledge pledge = pledgeOpt.get();
    pledge.recordPayment(rations.intValue(), now);
    pledges.save(pledge);
    return Optional.of(new PledgePaymentOutcome(pledge, rations.intValue()));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> metadataOf(Map<String, Object> data) {
    Object metadata = data.get("metadata");
    return metadata instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
  }

  /** Whether the customer picked the paid home-delivery shipping option on the Checkout page:
   *  {@code shipping_cost.amount_total > 0}. Null when the session had no shipping choice (no
   *  delivery fee configured) — the confirmation then stays silent about fulfilment. */
  private static Boolean deliverySelected(Map<String, Object> data) {
    if (!(data.get("shipping_cost") instanceof Map<?, ?> shipping)) {
      return null;
    }
    Long amount = asLong(shipping.get("amount_total"));
    return amount == null ? null : amount > 0;
  }

  /** Meta's {@code inventory} is the only stock counter. Best-effort: a Meta failure is logged and
   *  never fails the webhook; the operator sees the real count on the next dashboard refresh. */
  private void decrementStockForCompletedPayment(PaymentId paymentId) {
    List<PaymentItemRepository.PaymentItem> items = paymentItems.findByPaymentId(paymentId);
    if (items.isEmpty()) return; // Payment Link path — no per-item snapshot.
    Optional<Payment> updated = payments.findById(paymentId);
    if (updated.isEmpty()) return;
    BotId botId = updated.get().botId();
    List<String> skus = items.stream().map(PaymentItemRepository.PaymentItem::retailerId).toList();
    Map<String, CatalogProduct> products = catalogProducts.byRetailerId(botId, skus);
    boolean changed = false;
    for (PaymentItemRepository.PaymentItem item : items) {
      CatalogProduct p = products.get(item.retailerId());
      if (p == null || p.inventory() == null) continue; // deleted since checkout, or untracked
      int remaining = (int) Math.max(0L, p.inventory() - item.quantity());
      try {
        meta.setInventory(p.metaProductId(), remaining, remaining > 0);
        changed = true;
      } catch (RuntimeException ex) {
        log.log(System.Logger.Level.WARNING, "[stock] Meta inventory update failed for " + p.retailerId()
            + " (bot " + botId.value() + "): " + ex.getMessage());
      }
    }
    if (changed) catalogProducts.invalidate(botId);
  }

  // ── account.application.deauthorized ──────────────────────────────────────

  private void handleAccountDeauthorized(StripeEvent event, Instant now) {
    String accountId = event.account();
    if (accountId == null || accountId.isBlank()) {
      return;
    }
    Optional<StripeConnectedAccount> existing =
        accounts.findByStripeAccountId(StripeAccountId.of(accountId));
    if (existing.isEmpty()) {
      return;
    }
    StripeConnectedAccount account = existing.get();
    account.deauthorize(now);
    accounts.save(account);
  }

  // ── Field extraction ──────────────────────────────────────────────────────

  /** Stripe inlines payment_intent as either an id string or an expanded object. Accept both. */
  private static String paymentIntentIdFromData(Object value) {
    if (value instanceof String s) return s;
    if (value instanceof Map<?, ?> m) {
      Object id = m.get("id");
      return id instanceof String s ? s : null;
    }
    return null;
  }

  private static String asString(Object value) {
    return value instanceof String s && !s.isBlank() ? s : null;
  }

  private static Long asLong(Object value) {
    if (value instanceof Number n) return n.longValue();
    if (value instanceof String s) {
      try {
        return Long.parseLong(s.trim());
      } catch (NumberFormatException e) {
        return null;
      }
    }
    return null;
  }
}
