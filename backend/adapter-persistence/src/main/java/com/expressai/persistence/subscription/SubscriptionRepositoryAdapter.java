package com.expressai.persistence.subscription;

import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class SubscriptionRepositoryAdapter implements SubscriptionRepository {

  private final JpaSubscriptionRepository jpa;

  public SubscriptionRepositoryAdapter(JpaSubscriptionRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<Subscription> findByUserId(UserId userId) {
    return jpa.findById(userId.value()).map(SubscriptionRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<Subscription> findByStripeCustomerId(String stripeCustomerId) {
    if (stripeCustomerId == null || stripeCustomerId.isBlank()) {
      return Optional.empty();
    }
    return jpa.findByStripeCustomerId(stripeCustomerId).map(SubscriptionRepositoryAdapter::toDomain);
  }

  @Override
  public Subscription save(Subscription subscription) {
    SubscriptionJpaEntity row = jpa.findById(subscription.userId().value()).orElse(null);
    if (row == null) {
      row =
          new SubscriptionJpaEntity(
              subscription.userId().value(),
              subscription.plan().name(),
              subscription.status().name(),
              subscription.stripeCustomerId().orElse(null),
              subscription.stripeSubscriptionId().orElse(null),
              subscription.currentPeriodEnd().orElse(null),
              subscription.cancelAtPeriodEnd(),
              subscription.createdAt(),
              subscription.updatedAt());
    } else {
      row.setPlan(subscription.plan().name());
      row.setStatus(subscription.status().name());
      row.setStripeCustomerId(subscription.stripeCustomerId().orElse(null));
      row.setStripeSubscriptionId(subscription.stripeSubscriptionId().orElse(null));
      row.setCurrentPeriodEnd(subscription.currentPeriodEnd().orElse(null));
      row.setCancelAtPeriodEnd(subscription.cancelAtPeriodEnd());
      row.setUpdatedAt(subscription.updatedAt());
    }
    jpa.save(row);
    return subscription;
  }

  static Subscription toDomain(SubscriptionJpaEntity row) {
    return Subscription.rehydrate(
        UserId.of(row.getUserId()),
        Plan.valueOf(row.getPlan()),
        SubscriptionStatus.valueOf(row.getStatus()),
        row.getStripeCustomerId(),
        row.getStripeSubscriptionId(),
        row.getCurrentPeriodEnd(),
        row.isCancelAtPeriodEnd(),
        row.getCreatedAt(),
        row.getUpdatedAt());
  }
}
