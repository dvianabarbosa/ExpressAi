package com.expressai.persistence.referral;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaReferralRepository extends JpaRepository<ReferralJpaEntity, String> {

  Optional<ReferralJpaEntity> findByRefereeConversationId(String refereeConversationId);

  Optional<ReferralJpaEntity> findByRefereeConversationIdAndStatus(
      String refereeConversationId, String status);

  int countByBotIdAndCreatedAtGreaterThanEqual(String botId, Instant since);

  int countByReferrerConversationIdAndReminderQualifiedAtIsNotNull(String referrerConversationId);
}
