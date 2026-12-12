package com.expressai.persistence.payment;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaStripeConnectedAccountRepository
    extends JpaRepository<StripeConnectedAccountJpaEntity, String> {

  Optional<StripeConnectedAccountJpaEntity> findByStripeAccountId(String stripeAccountId);
}
