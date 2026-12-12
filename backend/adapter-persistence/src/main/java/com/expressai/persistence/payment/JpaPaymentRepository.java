package com.expressai.persistence.payment;

import com.expressai.domain.enums.PaymentStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaPaymentRepository extends JpaRepository<PaymentJpaEntity, String> {

  List<PaymentJpaEntity> findByConversationIdOrderByCreatedAtDesc(String conversationId);

  List<PaymentJpaEntity> findByOwnerUserIdOrderByCreatedAtDesc(String ownerUserId);

  List<PaymentJpaEntity> findByBotIdOrderByCreatedAtDesc(String botId);

  List<PaymentJpaEntity> findByDailyOrderPledgeIdAndStatus(
      String dailyOrderPledgeId, PaymentStatus status);

  boolean existsByBotAssetId(String botAssetId);
}
