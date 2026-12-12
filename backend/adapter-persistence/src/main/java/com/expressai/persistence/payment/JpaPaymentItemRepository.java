package com.expressai.persistence.payment;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaPaymentItemRepository
    extends JpaRepository<PaymentItemJpaEntity, PaymentItemJpaEntity.PK> {

  List<PaymentItemJpaEntity> findByPaymentId(String paymentId);
}
