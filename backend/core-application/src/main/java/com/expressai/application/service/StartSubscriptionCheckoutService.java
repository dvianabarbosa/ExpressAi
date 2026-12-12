package com.expressai.application.service;

import com.expressai.application.port.in.StartSubscriptionCheckoutUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.StripeBillingGateway;
import com.expressai.application.port.out.StripeBillingGateway.CheckoutSession;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public final class StartSubscriptionCheckoutService implements StartSubscriptionCheckoutUseCase {

  private final UserRepository users;
  private final SubscriptionRepository subscriptions;
  private final StripeBillingGateway billing;
  private final Clock clock;
  private final ProductFlavorPolicy productFlavor;
  private final String priceBasic;
  private final String pricePro;
  private final String appBaseUrl;

  public StartSubscriptionCheckoutService(
      UserRepository users,
      SubscriptionRepository subscriptions,
      StripeBillingGateway billing,
      Clock clock,
      ProductFlavorPolicy productFlavor,
      @Value("${expressai.billing.price-basic:}") String priceBasic,
      @Value("${expressai.billing.price-pro:}") String pricePro,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.users = Objects.requireNonNull(users, "users");
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.billing = Objects.requireNonNull(billing, "billing");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.productFlavor = Objects.requireNonNull(productFlavor, "productFlavor");
    this.priceBasic = priceBasic == null ? "" : priceBasic;
    this.pricePro = pricePro == null ? "" : pricePro;
    this.appBaseUrl = stripTrailing(appBaseUrl);
  }

  @Override
  public Result start(UserId userId, Plan plan) {
    String priceId = priceFor(plan);
    if (priceId.isBlank()) {
      throw new IllegalArgumentException(
          "Plan " + plan + " is not available for self-serve checkout");
    }
    User user =
        users
            .findById(userId)
            .orElseThrow(() -> new IllegalStateException("user not found: " + userId.value()));
    Instant now = clock.now();
    Subscription sub =
        subscriptions.findByUserId(userId).orElseGet(() -> Subscription.free(userId, now));

    // Get-or-create the Stripe customer once and remember it on the subscription, so the billing
    // portal works immediately and a second upgrade attempt never creates a duplicate customer.
    String customerId = sub.stripeCustomerId().orElse(null);
    if (customerId == null || customerId.isBlank()) {
      customerId = billing.createCustomer(user.email().value(), userId.value());
      sub.linkStripe(
          customerId,
          sub.stripeSubscriptionId().orElse(null),
          sub.currentPeriodEnd().orElse(null),
          now);
      subscriptions.save(sub);
    }

    String successUrl = appBaseUrl + "/dashboard/billing?upgrade=success";
    String cancelUrl = appBaseUrl + "/dashboard/billing?upgrade=cancel";
    CheckoutSession session =
        billing.createSubscriptionCheckout(
            customerId,
            priceId,
            userId.value(),
            successUrl,
            cancelUrl,
            null,
            productFlavor.flavor().name());
    return new Result(session.url());
  }

  private String priceFor(Plan plan) {
    return switch (plan) {
      case BASIC -> priceBasic;
      case PRO -> pricePro;
      default -> "";
    };
  }

  private static String stripTrailing(String url) {
    if (url == null) {
      return "";
    }
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
