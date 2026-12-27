package com.expressai.persistence.owneremail;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaOwnerSentEmailRepository extends JpaRepository<OwnerSentEmailJpaEntity, String> {

  List<OwnerSentEmailJpaEntity>
      findByBotIdAndRepliedAtIsNullAndSentAtGreaterThanEqualOrderBySentAtAsc(
          String botId, Instant since);

  List<OwnerSentEmailJpaEntity>
      findByConversationIdAndRepliedAtIsNotNullAndNotifiedAtIsNullOrderByRepliedAtAsc(
          String conversationId);

  @Query("SELECT DISTINCT e.botId FROM OwnerSentEmailJpaEntity e "
      + "WHERE e.repliedAt IS NULL AND e.sentAt >= :since")
  List<String> distinctBotIdsWithUnrepliedSince(@Param("since") Instant since);

  /** The conditional claim behind {@code OwnerSentEmailRepository.tryMarkNotified}: an UPDATE
   *  gated on {@code notified_at IS NULL} so two concurrent callers can't both win it. Returns the
   *  row count Spring Data reports for a {@code @Modifying} query — 1 for the caller that claimed
   *  the row, 0 for a caller that lost the race (or an unknown message id). */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE OwnerSentEmailJpaEntity e SET e.notifiedAt = :at "
      + "WHERE e.messageId = :messageId AND e.notifiedAt IS NULL")
  int tryMarkNotified(@Param("messageId") String messageId, @Param("at") Instant at);

  @Query("SELECT DISTINCT e.botId FROM OwnerSentEmailJpaEntity e "
      + "WHERE e.repliedAt IS NOT NULL AND e.notifiedAt IS NULL")
  List<String> distinctBotIdsWithHeldReplies();
}
