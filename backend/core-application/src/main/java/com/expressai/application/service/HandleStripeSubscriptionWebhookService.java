package com.expressai.application.service;

import com.expressai.application.port.in.HandleStripeSubscriptionWebhookUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.StripeBillingGateway;
import com.expressai.application.port.out.StripeBillingGateway.BillingEvent;
import com.expressai.application.port.out.StripeWebhookEventRepository;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.product.ProductFlavor;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Drives an account's {@link Subscription} from billing webhooks:
 *
 * <ul>
 *   <li>{@code checkout.session.completed} (mode=subscription) — bind the Stripe customer +
 *       subscription id to the account (resolved from {@code client_reference_id} = UserId).
 *   <li>{@code customer.subscription.created|updated} — activate/change the plan (mapped from the
 *       active price), status, paid-through date, and cancel-at-period-end.
 *   <li>{@code customer.subscription.deleted} — downgrade to FREE / CANCELED.
 * </ul>
 *
 * <p>Idempotent via the shared {@link StripeWebhookEventRepository} (Stripe event ids are globally
 * unique, so sharing the dedup log with the Connect webhook is safe).
 */
@Service
public final class HandleStripeSubscriptionWebhookService
    implements HandleStripeSubscriptionWebhookUseCase {

  private static final String EVENT_CHECKOUT_COMPLETED = "checkout.session.completed";
  private static final String EVENT_SUB_CREATED = "customer.subscription.created";
  private static final String EVENT_SUB_UPDATED = "customer.subscription.updated";
  private static final String EVENT_SUB_DELETED = "customer.subscription.deleted";

  private final StripeBillingGateway billing;
  private final StripeWebhookEventRepository events;
  private final SubscriptionRepository subscriptions;
  private final Clock clock;
  private final ProductFlavorPolicy productFlavor;
  private final String priceBasic;
  private final String pricePro;

  public HandleStripeSubscriptionWebhookService(
      StripeBillingGateway billing,
      StripeWebhookEventRepository events,
      SubscriptionRepository subscriptions,
      Clock clock,
      ProductFlavorPolicy productFlavor,
      @Value("${expressai.billing.price-basic:}") String priceBasic,
      @Value("${expressai.billing.price-pro:}") String pricePro) {
    this.billing = Objects.requireNonNull(billing, "billing");
    this.events = Objects.requireNonNull(events, "events");
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.productFlavor = Objects.requireNonNull(productFlavor, "productFlavor");
    this.priceBasic = priceBasic == null ? "" : priceBasic;
    this.pricePro = pricePro == null ? "" : pricePro;
  }

  @Override
  public Outcome handle(String rawBody, String signatureHeader) {
    Optional<BillingEvent> verified = billing.verifyAndParseWebhook(rawBody, signatureHeader);
    if (verified.isEmpty()) {
      return Outcome.REJECTED;
    }
    BillingEvent event = verified.get();
    Instant now = clock.now();
    if (!events.recordReceived(event.id(), event.type(), now)) {
      return Outcome.ACCEPTED; // duplicate delivery
    }
    try {
      switch (event.type()) {
        case EVENT_CHECKOUT_COMPLETED -> handleCheckoutCompleted(event.data(), now);
        case EVENT_SUB_CREATED, EVENT_SUB_UPDATED -> handleSubscriptionUpsert(event.data(), now);
        case EVENT_SUB_DELETED -> handleSubscriptionDeleted(event.data(), now);
        default -> {
          // accepted + logged so Stripe stops retrying
        }
      }
      events.markProcessed(event.id(), clock.now());
    } catch (RuntimeException e) {
      // Leave processed_at null for inspection; still ACCEPTED so Stripe stops retrying.
    }
    return Outcome.ACCEPTED;
  }

  private void handleCheckoutCompleted(Map<String, Object> data, Instant now) {
    if (!"subscription".equals(asString(data.get("mode")))) {
      return; // one-time payments never hit this endpoint, but guard anyway
    }
    // Both products bill on ONE Stripe account, and Stripe fans every event out to every
    // endpoint — so this deployment also receives the other product's checkouts. Only process
    // sessions tagged for this deployment; untagged sessions predate tagging and are the main
    // product's. Without this guard we would mint a Subscription row for a foreign UserId.
    String sessionProduct = checkoutProductTag(data);
    if (!sessionProduct.equals(productFlavor.flavor().name())) {
      return;
    }
    String userIdValue = asString(data.get("client_reference_id"));
    if (userIdValue == null) {
      return;
    }
    UserId userId = UserId.of(userIdValue);
    String customer = asString(data.get("customer"));
    String subscriptionId = asString(data.get("subscription"));
    Subscription sub =
        subscriptions.findByUserId(userId).orElseGet(() -> Subscription.free(userId, now));
    // Bind the Stripe customer + subscription; plan activation arrives via customer.subscription.*.
    sub.linkStripe(customer, subscriptionId, sub.currentPeriodEnd().orElse(null), now);
    subscriptions.save(sub);
  }

  private void handleSubscriptionUpsert(Map<String, Object> data, Instant now) {
    Optional<Subscription> subOpt =
        subscriptions.findByStripeCustomerId(asString(data.get("customer")));
    if (subOpt.isEmpty()) {
      return;
    }
    Subscription sub = subOpt.get();
    Plan plan = planForPrice(firstItemPriceId(data));
    if (plan == null) {
      plan = sub.plan(); // unknown price — keep the current plan, just refresh status/dates
    }
    sub.syncFromStripe(
        plan,
        mapStatus(asString(data.get("status"))),
        asString(data.get("id")),
        epochToInstant(data.get("current_period_end")),
        asBool(data.get("cancel_at_period_end")),
        now);
    subscriptions.save(sub);
  }

  private void handleSubscriptionDeleted(Map<String, Object> data, Instant now) {
    Optional<Subscription> subOpt =
        subscriptions.findByStripeCustomerId(asString(data.get("customer")));
    if (subOpt.isEmpty()) {
      return;
    }
    Subscription sub = subOpt.get();
    sub.syncFromStripe(
        Plan.FREE,
        SubscriptionStatus.CANCELED,
        asString(data.get("id")),
        epochToInstant(data.get("current_period_end")),
        false,
        now);
    subscriptions.save(sub);
  }

  /** {@code metadata.product} of the checkout session; missing/blank = legacy = EXPRESSAI. */
  private static String checkoutProductTag(Map<String, Object> data) {
    if (data.get("metadata") instanceof Map<?, ?> metadata
        && metadata.get("product") instanceof String s
        && !s.isBlank()) {
      return s;
    }
    return ProductFlavor.EXPRESSAI.name();
  }

  private Plan planForPrice(String priceId) {
    if (priceId == null) {
      return null;
    }
    if (!priceBasic.isBlank() && priceBasic.equals(priceId)) {
      return Plan.BASIC;
    }
    if (!pricePro.isBlank() && pricePro.equals(priceId)) {
      return Plan.PRO;
    }
    return null;
  }

  private static SubscriptionStatus mapStatus(String stripeStatus) {
    if (stripeStatus == null) {
      return SubscriptionStatus.ACTIVE;
    }
    return switch (stripeStatus) {
      case "active", "trialing" -> SubscriptionStatus.ACTIVE;
      case "past_due", "unpaid" -> SubscriptionStatus.PAST_DUE;
      default -> SubscriptionStatus.CANCELED;
    };
  }

  /** Walks {@code items.data[0].price.id} out of the raw subscription object. */
  private static String firstItemPriceId(Map<String, Object> data) {
    if (!(data.get("items") instanceof Map<?, ?> items)) {
      return null;
    }
    if (!(items.get("data") instanceof List<?> list) || list.isEmpty()) {
      return null;
    }
    if (!(list.get(0) instanceof Map<?, ?> first)) {
      return null;
    }
    if (!(first.get("price") instanceof Map<?, ?> price)) {
      return null;
    }
    return price.get("id") instanceof String s ? s : null;
  }

  private static Instant epochToInstant(Object value) {
    return value instanceof Number n ? Instant.ofEpochSecond(n.longValue()) : null;
  }

  private static boolean asBool(Object value) {
    return value instanceof Boolean b && b;
  }

  private static String asString(Object value) {
    return value instanceof String s && !s.isBlank() ? s : null;
  }
}
