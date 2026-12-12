package com.expressai.application.service;

import com.expressai.application.port.in.OpenBillingPortalUseCase;
import com.expressai.application.port.out.StripeBillingGateway;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public final class OpenBillingPortalService implements OpenBillingPortalUseCase {

  private final SubscriptionRepository subscriptions;
  private final StripeBillingGateway billing;
  private final String appBaseUrl;

  public OpenBillingPortalService(
      SubscriptionRepository subscriptions,
      StripeBillingGateway billing,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.billing = Objects.requireNonNull(billing, "billing");
    this.appBaseUrl =
        appBaseUrl == null
            ? ""
            : (appBaseUrl.endsWith("/")
                ? appBaseUrl.substring(0, appBaseUrl.length() - 1)
                : appBaseUrl);
  }

  @Override
  public Result open(UserId userId) {
    String customerId =
        subscriptions
            .findByUserId(userId)
            .flatMap(Subscription::stripeCustomerId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "no Stripe customer for account " + userId.value() + " — subscribe first"));
    String url = billing.createPortalSession(customerId, appBaseUrl + "/dashboard/billing");
    return new Result(url);
  }
}
