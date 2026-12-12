package com.expressai.persistence.pendingaiturn;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaPendingAiTurnRepository extends JpaRepository<PendingAiTurnJpaEntity, String> {

  /** Sliding-window upsert — see {@link com.expressai.application.port.out.PendingAiTurnRepository}.
   *  LEAST() is the hard cap: it needs no separate bookkeeping and cannot drift.
   *
   *  <p><b>{@code claimed_at = NULL} pins this design to a single worker. Do not scale out without
   *  changing it.</b> Clearing the claim is what lets a message arriving mid-turn be picked up by
   *  the very next tick instead of waiting out the 600s reclaim window — but it also un-claims a
   *  row whose turn is still running, and the row carries no "a worker is on this" state of its
   *  own. Nothing stops a second claimer except that there is only one: {@code
   *  RunPendingAiTurnService.run} blocks until its batch finishes and {@code burstTurnScheduler}
   *  has pool size 1, so a single JVM cannot tick again mid-turn. With two replicas, replica B
   *  claims the un-claimed row and runs a concurrent turn on the same conversation — two replies
   *  and two sets of tool side effects. Adding a replica requires replacing this line with a real
   *  running/re-armed distinction first (see {@code PendingAiTurnScheduler}'s javadoc). */
  @Modifying
  @Query(
      value =
          "INSERT INTO pending_ai_turns "
              + "(conversation_id, bot_id, first_seen_at, fire_at, revision, claimed_at) "
              + "VALUES (:id, :botId, :now, "
              + "        CAST(:now AS timestamptz) + make_interval(secs => CAST(:idleSeconds AS int)), 1, NULL) "
              + "ON CONFLICT (conversation_id) DO UPDATE "
              + "SET fire_at = LEAST("
              + "      CAST(:now AS timestamptz) + make_interval(secs => CAST(:idleSeconds AS int)), "
              + "      pending_ai_turns.first_seen_at "
              + "        + make_interval(secs => CAST(:maxSeconds AS int))), "
              + "    revision = pending_ai_turns.revision + 1, "
              + "    claimed_at = NULL",
      nativeQuery = true)
  void enqueue(
      @Param("id") String id,
      @Param("botId") String botId,
      @Param("now") Instant now,
      @Param("idleSeconds") int idleSeconds,
      @Param("maxSeconds") int maxSeconds);

  /** The due rows, locked against concurrent claimers. SKIP LOCKED lets a second tick pass over
   *  rows this one already holds rather than blocking on them. */
  @Query(
      value =
          "SELECT * FROM pending_ai_turns "
              + "WHERE fire_at <= CAST(:now AS timestamptz) "
              + "  AND (claimed_at IS NULL "
              + "       OR claimed_at < CAST(:now AS timestamptz) - make_interval(secs => CAST(:reclaimSeconds AS int))) "
              + "ORDER BY fire_at "
              + "LIMIT :batch "
              + "FOR UPDATE SKIP LOCKED",
      nativeQuery = true)
  List<PendingAiTurnJpaEntity> lockDue(
      @Param("now") Instant now,
      @Param("reclaimSeconds") int reclaimSeconds,
      @Param("batch") int batch);

  @Modifying
  @Query(
      value = "UPDATE pending_ai_turns SET claimed_at = :now WHERE conversation_id IN (:ids)",
      nativeQuery = true)
  void markClaimed(@Param("ids") List<String> ids, @Param("now") Instant now);

  @Modifying
  @Query(
      value = "DELETE FROM pending_ai_turns "
          + "WHERE conversation_id = :id AND revision = :revision",
      nativeQuery = true)
  int deleteIfRevisionMatches(@Param("id") String id, @Param("revision") long revision);
}
