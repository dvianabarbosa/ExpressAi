package com.expressai.application.service;

import com.expressai.application.port.in.CreatePledgeCheckoutUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.PaymentRepository;
import com.expressai.application.port.out.ReferralDiscountRepository;
import com.expressai.application.port.out.StripeConnectedAccountRepository;
import com.expressai.application.port.out.StripeGateway;
import com.expressai.application.port.out.StripeGateway.CheckoutSessionResult;
import com.expressai.application.port.out.StripeGateway.DynamicPrice;
import com.expressai.application.port.out.StripeGateway.LineItem;
import com.expressai.application.port.out.StripeGateway.ShippingOption;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.application.service.support.WebhookPayloads;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Payment;
import com.expressai.domain.entity.ReferralDiscount;
import com.expressai.domain.entity.StripeConnectedAccount;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.PaymentId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Builds the Stripe Checkout Session that PRE-PAYS a batch pledge (pay-first bots). The ración has
 * no registered Stripe Price — the dish rotates daily — so the line item uses an inline dynamic
 * price: the bot's per-ración amount under a per-day product label. Payment methods are pinned to
 * the bot's allowed rails (for example a bot that takes Bizum only), so the customer cannot pay by card even if
 * the connected account has cards enabled.
 *
 * <p>Mirrors {@link CreateOrderCheckoutService}: a PENDING {@code Payment} row is minted up-front,
 * its id rides as {@code client_reference_id}, and the webhook flips it COMPLETED. The session
 * metadata additionally carries {@code purpose=batch_pledge} + the pledge id/rations so the
 * webhook can mark the pledge paid and confirm to the customer.
 */
@Service
public final class CreatePledgeCheckoutService implements CreatePledgeCheckoutUseCase {

  private static final System.Logger log =
      System.getLogger(CreatePledgeCheckoutService.class.getName());

  private final PaymentRepository payments;
  private final StripeConnectedAccountRepository accounts;
  private final ReferralDiscountRepository referralDiscounts;
  private final StripeGateway stripe;
  private final IdGenerator ids;
  private final Clock clock;
  private final WebhookEventPublisher webhookEvents;
  private final String successUrl;
  private final String cancelUrl;
  private final String shortUrlBase;

  public CreatePledgeCheckoutService(
      PaymentRepository payments,
      StripeConnectedAccountRepository accounts,
      ReferralDiscountRepository referralDiscounts,
      StripeGateway stripe,
      IdGenerator ids,
      Clock clock,
      WebhookEventPublisher webhookEvents,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.payments = Objects.requireNonNull(payments, "payments");
    this.accounts = Objects.requireNonNull(accounts, "accounts");
    this.referralDiscounts = Objects.requireNonNull(referralDiscounts, "referralDiscounts");
    this.stripe = Objects.requireNonNull(stripe, "stripe");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.webhookEvents = Objects.requireNonNull(webhookEvents, "webhookEvents");
    String base = appBaseUrl.endsWith("/")
        ? appBaseUrl.substring(0, appBaseUrl.length() - 1) : appBaseUrl;
    this.successUrl = base + "/checkout/success?session_id={CHECKOUT_SESSION_ID}";
    this.cancelUrl = base + "/checkout/cancel";
    this.shortUrlBase = base + "/c/";
  }

  @Override
  public Optional<Result> create(Command command) {
    Objects.requireNonNull(command, "command");
    Bot bot = command.bot();
    if (command.rations() < 1 || bot.batchPrepayPriceMinor().isEmpty()) {
      return Optional.empty();
    }
    Optional<StripeConnectedAccount> account = accounts.findByUserId(bot.ownerId());
    if (account.isEmpty() || !account.get().isActive()) {
      return Optional.empty();
    }

    // A pending referral discount (referee's first-order % or a referrer's reward) is baked
    // straight into the unit price — Bizum has no coupon UI, so the link itself must charge the
    // discounted amount. The webhook marks the discount APPLIED once this payment completes.
    int discountPercent = referralDiscounts
        .findPendingByConversationId(command.conversation().id())
        .map(ReferralDiscount::percentOff)
        .filter(pct -> pct > 0 && pct < 100)
        .orElse(0);
    // Per-dish price for the service date (override → weekday menu price → flat batch price).
    long unitPrice = bot.rationPriceFor(command.pledge().serviceDate())
        .orElseGet(() -> bot.batchPrepayPriceMinor().get());
    if (discountPercent > 0) {
      // Stripe (and Bizum) refuse charges under 0.50 € — never discount below the floor.
      unitPrice = Math.max(
          Bot.MIN_PREPAY_PRICE_MINOR,
          Math.round(unitPrice * (100 - discountPercent) / 100.0));
    }
    String currency = "EUR";
    PaymentId paymentId = PaymentId.of(ids.newId());
    Payment payment =
        Payment.startForCheckoutSession(
            paymentId,
            bot.id(),
            command.conversation().id(),
            bot.ownerId(),
            account.get().stripeAccountId(),
            clock.now());

    LineItem lineItem = LineItem.ofDynamicPrice(
        new DynamicPrice(currency, unitPrice, rationLabel(bot, command, discountPercent)),
        command.rations());

    // Pickup vs home delivery, chosen by the customer ON the Stripe page. Pickup (free) comes
    // first so it is the preselected default — delivery is an explicit upgrade with its fee.
    List<ShippingOption> shippingOptions = bot.batchPrepayDeliveryFeeMinor()
        .map(fee -> {
          boolean en = "en".equals(bot.language());
          String feeLabel = String.format(java.util.Locale.ROOT, "%.2f €", fee / 100.0);
          return List.of(
              new ShippingOption(en ? "Pickup (free)" : "Recogida en local (gratis)", 0L, currency),
              new ShippingOption(
                  en ? "Home delivery (+" + feeLabel + ")"
                      : "Entrega a domicilio (+" + feeLabel + ")",
                  fee, currency));
        })
        .orElse(List.of());

    Map<String, String> metadata = new HashMap<>();
    metadata.put("payment_id", paymentId.value());
    metadata.put("bot_id", bot.id().value());
    metadata.put("conversation_id", command.conversation().id().value());
    metadata.put(METADATA_PURPOSE, PURPOSE_BATCH_PLEDGE);
    metadata.put(METADATA_PLEDGE_ID, command.pledge().id().value());
    metadata.put(METADATA_PLEDGE_RATIONS, String.valueOf(command.rations()));
    metadata.put("service_date", command.pledge().serviceDate().toString());

    CheckoutSessionResult session;
    try {
      session =
          stripe.createCheckoutSession(
              account.get().stripeAccountId(),
              List.of(lineItem),
              bot.checkoutPaymentMethods(),
              shippingOptions,
              paymentId.value(),
              successUrl,
              cancelUrl,
              metadata,
              bot.language());
    } catch (RuntimeException ex) {
      // Same rule as the order checkout: a gateway failure must not leave an orphan PENDING row.
      log.log(System.Logger.Level.WARNING, "pledge checkout session failed: " + ex);
      return Optional.empty();
    }
    payment.markCheckoutSessionCreated(session.sessionId(), session.url());
    // Bind the payment to its pledge so a cancelled day can find (and refund) the money.
    payment.linkDailyOrderPledge(command.pledge().id());
    payments.save(payment);
    webhookEvents.publish(
        bot.id(), WebhookEventType.ORDER_CREATED, WebhookPayloads.order(payment));

    return Optional.of(
        new Result(
            shortUrlBase + paymentId.value(), unitPrice * command.rations(), currency,
            discountPercent));
  }

  /** What the customer sees on the Stripe page: the day's dish when the owner's menu table has
   *  one, else a generic ración label, always with the delivery date — plus the referral discount
   *  when one is baked into the price, so the lower amount is self-explanatory. */
  private static String rationLabel(Bot bot, Command command, int discountPercent) {
    String date = command.pledge().serviceDate().toString();
    Optional<String> dish = bot.dailyReminderValueFor(command.pledge().serviceDate());
    boolean en = "en".equals(bot.language());
    String base = en ? "Daily menu portion" : "Ración del día";
    String label = dish.map(d -> d + " — " + base + " (" + date + ")")
        .orElse(base + " (" + date + ")");
    if (discountPercent > 0) {
      label += en
          ? " · " + discountPercent + "% referral discount applied"
          : " · " + discountPercent + "% descuento de referido aplicado";
    }
    return label;
  }
}
