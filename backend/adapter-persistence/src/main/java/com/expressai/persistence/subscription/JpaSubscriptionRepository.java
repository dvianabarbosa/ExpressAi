package com.expressai.persistence.subscription;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaSubscriptionRepository extends JpaRepository<SubscriptionJpaEntity, String> {

  Optional<SubscriptionJpaEntity> findByStripeCustomerId(String stripeCustomerId);
}
