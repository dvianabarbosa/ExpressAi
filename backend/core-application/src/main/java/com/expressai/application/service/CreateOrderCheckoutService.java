package com.expressai.application.service;

import com.expressai.application.catalog.BotCatalogProducts;
import com.expressai.application.port.in.CreateOrderCheckoutUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.MetaCatalogGateway.CatalogProduct;
import com.expressai.application.port.out.PaymentItemRepository;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.CheckoutSessionResult;
import com.expressai.application.port.out.StripeGateway.LineItem;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.PaymentId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Builds a Stripe Checkout Session for an order composed of N catalog products. Mints a single
 * {@code Payment} row up-front (status PENDING) whose id is sent to Stripe as
 * {@code client_reference_id}; the webhook handler flips it to COMPLETED on
 * {@code checkout.session.completed} and fires the success WhatsApp message.
 *
 * <p>Success/cancel URLs are built from {@code expressai.app.base-url} so the operator can
 * deploy us behind any public host. The {@code {CHECKOUT_SESSION_ID}} placeholder is a Stripe-
 * defined template literal — Stripe substitutes the actual session id at redirect time so the
 * success page can read it from query string.
 */
@Service
public final class CreateOrderCheckoutService implements CreateOrderCheckoutUseCase {

  private static final System.Logger log =
      System.getLogger(CreateOrderCheckoutService.class.getName());

  private final BotRepository bots;
  private final BotCatalogProducts catalogProducts;
  private final PaymentRepository payments;
  private final PaymentItemRepository paymentItems;
  private final ConversationRepository conversations;
  private final StripeConnectedAccountRepository accounts;
  private final StripeGateway stripe;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;
  private final String successUrl;
  private final String cancelUrl;
  private final String shortUrlBase;

  public CreateOrderCheckoutService(
      BotRepository bots,
      BotCatalogProducts catalogProducts,
      PaymentRepository payments,
      PaymentItemRepository paymentItems,
      ConversationRepository conversations,
      StripeConnectedAccountRepository accounts,
      StripeGateway stripe,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.catalogProducts = Objects.requireNonNull(catalogProducts, "catalogProducts");
    this.payments = Objects.requireNonNull(payments, "payments");
    this.paymentItems = Objects.requireNonNull(paymentItems, "paymentItems");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.accounts = Objects.requireNonNull(accounts, "accounts");
    this.stripe = Objects.requireNonNull(stripe, "stripe");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
    String base = stripTrailing(Objects.requireNonNull(appBaseUrl, "appBaseUrl"));
    this.successUrl = base + "/checkout/success?session_id={CHECKOUT_SESSION_ID}";
    this.cancelUrl = base + "/checkout/cancel";
    this.shortUrlBase = base + "/c/";
  }

  @Override
  public Optional<Checkout> createDetailed(Command command) {
    Objects.requireNonNull(command, "command");
    if (command.items().isEmpty()) {
      return Optional.empty();
    }
    Optional<Conversation> conversation = conversations.findById(command.conversationId());
    if (conversation.isEmpty()) {
      return Optional.empty();
    }

    Optional<Bot> checkoutBot = bots.findById(command.botId());
    if (checkoutBot.isEmpty()) return Optional.empty();
    Bot bot = checkoutBot.get();

    // Resolve every line against the bot's Meta catalog (cached; refreshed once on a miss). Refuse
    // unknown, out-of-stock or under-stocked items. Stock is checked at session-creation time, not
    // at payment-completion time — two simultaneous checkouts can race past the last unit (V1).
    List<String> skus = command.items().stream().map(Item::retailerId).toList();
    Map<String, CatalogProduct> products = catalogProducts.byRetailerId(command.botId(), skus);
    List<CatalogProduct> resolved = new ArrayList<>(command.items().size());
    for (Item it : command.items()) {
      CatalogProduct p = products.get(it.retailerId());
      if (p == null || !p.available()) return Optional.empty();
      if (p.inventory() != null && p.inventory() < it.quantity()) return Optional.empty();
      resolved.add(p);
    }

    Optional<StripeConnectedAccount> account = accounts.findByUserId(bot.ownerId());
    if (account.isEmpty() || !account.get().isActive()) {
      return Optional.empty();
    }

    PaymentId paymentId = PaymentId.of(ids.newId());
    Payment payment =
        Payment.startForCheckoutSession(
            paymentId,
            command.botId(),
            command.conversationId(),
            bot.ownerId(),
            account.get().stripeAccountId(),
            clock.now());

    // Inline price_data (like the pledge checkout) instead of a saved Stripe price id: a saved
    // price can be archived on Stripe out from under us ("The price specified is inactive", seen
    // live 2026-07-10), while the amount/name snapshot from the catalog product can't rot.
    List<LineItem> lineItems = new ArrayList<>(command.items().size());
    for (int i = 0; i < command.items().size(); i++) {
      CatalogProduct p = resolved.get(i);
      lineItems.add(LineItem.ofDynamicPrice(
          new StripeGateway.DynamicPrice(p.currency(), p.amountMinor(), p.name()),
          command.items().get(i).quantity()));
    }

    // The bot's payment-rail restriction (e.g. Bizum-only) applies to every checkout it mints,
    // and the bot's language pins the Checkout page locale (browser auto-detection inside the
    // WhatsApp webview often lands on English).
    List<String> paymentMethodTypes = bot.checkoutPaymentMethods();
    String locale = bot.language();
    List<StripeGateway.ShippingOption> shippingOptions =
        shippingOptionsFor(bot, command.fulfilment());

    Map<String, String> metadata = new HashMap<>();
    metadata.put("payment_id", paymentId.value());
    metadata.put("bot_id", command.botId().value());
    metadata.put("conversation_id", command.conversationId().value());

    CheckoutSessionResult session;
    try {
      session =
          stripe.createCheckoutSession(
              account.get().stripeAccountId(),
              lineItems,
              paymentMethodTypes,
              shippingOptions,
              paymentId.value(),
              successUrl,
              cancelUrl,
              metadata,
              locale);
    } catch (RuntimeException ex) {
      // Gateway failure: don't persist the Payment row — otherwise we'd accumulate orphan PENDING
      // rows that never see a webhook event. Return empty so the caller can apologise to the user.
      // Loud on purpose: a swallowed Stripe error once made a failed checkout undiagnosable.
      log.log(System.Logger.Level.WARNING,
          "order checkout session failed bot=" + command.botId().value()
              + " conversation=" + command.conversationId().value() + ": " + ex);
      return Optional.empty();
    }
    // Persist the row with the session id and full URL so (a) the webhook can resolve via
    // session-id if Stripe somehow loses the client_reference_id and (b) the short-URL redirect
    // endpoint can 302 to Stripe without an extra API round-trip on every customer click.
    payment.markCheckoutSessionCreated(session.sessionId(), session.url());
    payments.save(payment);
    webhookEvents.publish(
        command.botId(), WebhookEventType.ORDER_CREATED, WebhookPayloads.order(payment));

    // Snapshot the line items — the webhook handler reads this to decrement stock on completion.
    // We snapshot name + unit price too so the table can serve as an audit log even after the
    // catalog product is renamed or its price changes.
    List<PaymentItemRepository.PaymentItem> snapshots = new ArrayList<>(command.items().size());
    for (int i = 0; i < command.items().size(); i++) {
      CatalogProduct p = resolved.get(i);
      snapshots.add(
          new PaymentItemRepository.PaymentItem(
              p.retailerId(),
              command.items().get(i).quantity(),
              p.amountMinor(),
              p.currency(),
              p.name()));
    }
    paymentItems.saveAll(paymentId, snapshots);

    // Return our short URL, not Stripe's. LLMs (and some messaging apps) strip the #fid…
    // fragment Stripe needs to authenticate the page; our short URL is fragment-free and the
    // backend redirect at /api/checkout/{paymentId} 302s to the stored full Stripe URL.
    return Optional.of(new Checkout(shortUrlBase + paymentId.value(), payment.id()));
  }

  /**
   * The fulfilment choice rides as Stripe shipping options.
   *
   * <p>{@code fulfilment == null} (the chat channel) keeps the original behaviour exactly: when
   * the bot has a delivery fee configured, offer both and let the customer pick — pickup (free)
   * first, so it is preselected.
   *
   * <p>When the caller already agreed a mode with the customer, the page must offer <b>only</b>
   * that mode, or the amount charged can diverge from the amount quoted:
   * <ul>
   *   <li>{@code DELIVERY} → exactly one option, the delivery fee, so it cannot be skipped
   *       (uncollected fee). None when the bot has no fee configured — delivery is free there, so
   *       there is nothing to charge and nothing to skip.</li>
   *   <li>{@code PICKUP} → no options at all. A zero-cost "pickup" option would charge the same,
   *       but any shipping option makes Stripe collect a delivery address (see
   *       {@code StripeGatewayImpl}), and asking a pickup customer for a delivery address that
   *       nothing downstream reads is friction plus a second, unreconciled address. Offering
   *       nothing makes an overcharge structurally impossible, which is the property that matters
   *       on a channel with no refund path.</li>
   * </ul>
   */
  private static List<StripeGateway.ShippingOption> shippingOptionsFor(
      com.expressai.domain.entity.Bot bot, Fulfilment fulfilment) {
    if (fulfilment == Fulfilment.PICKUP) {
      return List.of();
    }
    Optional<Long> fee = bot.batchPrepayDeliveryFeeMinor();
    if (fee.isEmpty()) {
      return List.of();
    }
    boolean en = "en".equals(bot.language());
    String feeLabel = String.format(java.util.Locale.ROOT, "%.2f €", fee.get() / 100.0);
    StripeGateway.ShippingOption delivery = new StripeGateway.ShippingOption(
        en ? "Home delivery (+" + feeLabel + ")" : "Entrega a domicilio (+" + feeLabel + ")",
        fee.get(), "EUR");
    if (fulfilment == Fulfilment.DELIVERY) {
      return List.of(delivery);
    }
    return List.of(
        new StripeGateway.ShippingOption(
            en ? "Pickup (free)" : "Recogida en local (gratis)", 0L, "EUR"),
        delivery);
  }

  private static String stripTrailing(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
