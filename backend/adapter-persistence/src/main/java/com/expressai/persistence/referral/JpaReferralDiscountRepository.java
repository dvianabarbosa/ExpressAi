package com.expressai.persistence.referral;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaReferralDiscountRepository extends JpaRepository<ReferralDiscountJpaEntity, String> {

  Optional<ReferralDiscountJpaEntity> findByConversationIdAndStatus(
      String conversationId, String status);

  int countByConversationIdAndReasonAndCreatedAtGreaterThanEqual(
      String conversationId, String reason, Instant since);
}
