package com.expressai.persistence.ownerevent;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaOwnerConversationEventRepository
    extends JpaRepository<OwnerConversationEventJpaEntity, String> {

  @Query("SELECT DISTINCT e.botId FROM OwnerConversationEventJpaEntity e WHERE e.notifiedAt IS NULL")
  List<String> distinctBotIdsWithPending();

  List<OwnerConversationEventJpaEntity> findByBotIdAndNotifiedAtIsNullOrderByOccurredAtAsc(
      String botId);

  List<OwnerConversationEventJpaEntity>
      findByBotIdAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
          String botId, Instant since, Pageable page);

  /** The conditional claim: gated on {@code notified_at IS NULL} so two concurrent callers
   *  cannot both win. Returns 1 for the winner, 0 for a loser or an unknown id. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE OwnerConversationEventJpaEntity e SET e.notifiedAt = :at "
      + "WHERE e.id = :id AND e.notifiedAt IS NULL")
  int tryClaim(@Param("id") String id, @Param("at") Instant at);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE OwnerConversationEventJpaEntity e SET e.outcome = :outcome "
      + "WHERE e.id IN (:ids) AND e.notifiedAt IS NOT NULL")
  int setOutcome(@Param("ids") List<String> ids, @Param("outcome") String outcome);
}
