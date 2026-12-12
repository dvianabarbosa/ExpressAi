package com.expressai.persistence.payment;

import org.springframework.data.jpa.repository.JpaRepository;

interface JpaStripeWebhookEventRepository
    extends JpaRepository<StripeWebhookEventJpaEntity, String> {}
