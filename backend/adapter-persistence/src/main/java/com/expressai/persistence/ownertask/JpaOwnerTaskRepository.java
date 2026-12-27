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

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE OwnerTaskJpaEntity t SET t.status = :status, t.rounds = :rounds, "
      + "t.progress = :progress, t.report = :report, t.error = :error, t.finishedAt = :finished, "
      + "t.updatedAt = :at WHERE t.id = :id AND t.status = 'RUNNING'")
  int updateRunning(@Param("id") String id, @Param("status") String status,
      @Param("rounds") int rounds, @Param("progress") String progress,
      @Param("report") String report, @Param("error") String error,
      @Param("finished") Instant finished, @Param("at") Instant at);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE OwnerTaskJpaEntity t SET t.status = 'CANCELLED', t.finishedAt = :now, "
      + "t.deliveredAt = :now, t.updatedAt = :now "
      + "WHERE t.id = :id AND t.status IN ('QUEUED', 'RUNNING')")
  int cancelActive(@Param("id") String id, @Param("now") Instant now);

  @Query(value = "SELECT report_offset FROM owner_tasks WHERE id = :id", nativeQuery = true)
  int reportOffset(@Param("id") String id);

  @Modifying(flushAutomatically = true)
  @Query(value = "UPDATE owner_tasks SET report_offset = greatest(report_offset, :position) "
      + "WHERE id = :id AND delivered_at IS NOT NULL", nativeQuery = true)
  int advanceReport(@Param("id") String id, @Param("position") int position);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE OwnerTaskJpaEntity t SET t.deliveredAt = null WHERE t.id = :id "
      + "AND t.deliveredAt = :at AND t.status IN ('DONE','FAILED')")
  int releaseDelivery(@Param("id") String id, @Param("at") Instant at);
}
