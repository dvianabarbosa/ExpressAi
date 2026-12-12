package com.expressai.persistence.referral;

import com.expressai.application.port.out.ReferralRepository;
import com.expressai.domain.entity.Referral;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ReferralId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ReferralRepositoryAdapter implements ReferralRepository {

  private final JpaReferralRepository jpa;

  public ReferralRepositoryAdapter(JpaReferralRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Referral save(Referral referral) {
    ReferralJpaEntity row = jpa.findById(referral.id().value())
        .orElseGet(() -> new ReferralJpaEntity(
            referral.id().value(),
            referral.botId().value(),
            referral.referrerConversationId().value(),
            referral.refereeConversationId().value(),
            referral.codeUsed(),
            referral.status().name(),
            referral.createdAt(),
            referral.completedAt().orElse(null)));
    row.setStatus(referral.status().name());
    row.setCompletedAt(referral.completedAt().orElse(null));
    row.setReminderQualifiedAt(referral.reminderQualifiedAt().orElse(null));
    jpa.save(row);
    return referral;
  }

  @Override
  public int countByBotIdCreatedSince(BotId botId, Instant since) {
    return jpa.countByBotIdAndCreatedAtGreaterThanEqual(botId.value(), since);
  }

  @Override
  public int countReminderQualifiedByReferrer(ConversationId referrerConversationId) {
    return jpa.countByReferrerConversationIdAndReminderQualifiedAtIsNotNull(
        referrerConversationId.value());
  }

  @Override
  public Optional<Referral> findByRefereeConversationId(ConversationId refereeConversationId) {
    return jpa.findByRefereeConversationId(refereeConversationId.value())
        .map(ReferralRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<Referral> findPendingFirstOrderByRefereeConversationId(
      ConversationId refereeConversationId) {
    return jpa
        .findByRefereeConversationIdAndStatus(
            refereeConversationId.value(), Referral.Status.PENDING_FIRST_ORDER.name())
        .map(ReferralRepositoryAdapter::toDomain);
  }

  private static Referral toDomain(ReferralJpaEntity row) {
    return Referral.rehydrate(
        ReferralId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getReferrerConversationId()),
        ConversationId.of(row.getRefereeConversationId()),
        row.getCodeUsed(),
        Referral.Status.valueOf(row.getStatus()),
        row.getCreatedAt(),
        row.getCompletedAt(),
        row.getReminderQualifiedAt());
  }
}
