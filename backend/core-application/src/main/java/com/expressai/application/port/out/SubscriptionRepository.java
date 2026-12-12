package com.expressai.application.port.out;

import com.expressai.domain.entity.Subscription;
import com.expressai.domain.id.UserId;
import java.util.Optional;

/** Persistence for account subscriptions. An empty result means the implicit FREE tier. */
public interface SubscriptionRepository {

  Optional<Subscription> findByUserId(UserId userId);

  /** Resolves the account behind a Stripe customer id — used by subscription webhooks, which carry
   *  the {@code cus_...} but not our {@code UserId}. Empty when blank or unknown. */
  Optional<Subscription> findByStripeCustomerId(String stripeCustomerId);

  Subscription save(Subscription subscription);
}
