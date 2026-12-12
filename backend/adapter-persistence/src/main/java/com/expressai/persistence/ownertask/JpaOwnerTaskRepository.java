package com.expressai.persistence.ownertask;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaOwnerTaskRepository extends JpaRepository<OwnerTaskJpaEntity, String> {

  Optional<OwnerTaskJpaEntity> findFirstByConversationIdAndStatusIn(
      String conversationId, List<String> statuses);

  List<OwnerTaskJpaEntity> findByConversationIdOrderByCreatedAtDesc(
      String conversationId, Limit limit);

  List<OwnerTaskJpaEntity> findByConversationIdAndStatusInAndDeliveredAtIsNullOrderByFinishedAtAsc(
      String conversationId, List<String> statuses);

  List<OwnerTaskJpaEntity> findByStatusAndCreatedAtLessThanOrderByCreatedAtAsc(
      String status, Instant cutoff, Limit limit);

  List<OwnerTaskJpaEntity> findByStatusAndUpdatedAtLessThanOrderByUpdatedAtAsc(
      String status, Instant cutoff, Limit limit);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update OwnerTaskJpaEntity t set t.status = 'RUNNING', t.startedAt = :now, "
      + "t.updatedAt = :now where t.id = :id and t.status = 'QUEUED'")
  int claim(@Param("id") String id, @Param("now") Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update OwnerTaskJpaEntity t set t.deliveredAt = :now, t.updatedAt = :now "
      + "where t.id = :id and t.deliveredAt is null and t.status in ('DONE', 'FAILED')")
  int claimDelivery(@Param("id") String id, @Param("now") Instant now);
}
