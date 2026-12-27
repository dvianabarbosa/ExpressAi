package com.expressai.application.port.out;

import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OwnerTaskId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Owner background tasks (spec 2026-09-09-owner-background-tasks-design). */
public interface OwnerTaskRepository {

  void save(OwnerTask task);
  void afterCommit(Runnable submission);

  Optional<OwnerTask> findById(OwnerTaskId id);

  /** The one QUEUED or RUNNING task of a thread, if any (partial unique index in V115). */
  Optional<OwnerTask> findActiveByConversation(ConversationId id);

  /** Newest first. */
  List<OwnerTask> findRecentByConversation(ConversationId id, int limit);

  /** DONE or FAILED with no delivered_at, oldest first. */
  List<OwnerTask> findUndeliveredByConversation(ConversationId id);

  /** QUEUED rows created before {@code cutoff}, oldest first. */
  List<OwnerTask> findQueuedBefore(Instant cutoff, int limit);

  /** RUNNING rows whose heartbeat (updated_at) is older than {@code heartbeatCutoff}. */
  List<OwnerTask> findRunningStaleBefore(Instant heartbeatCutoff, int limit);

  /** One conditional UPDATE QUEUED → RUNNING. True when this call won the row. */
  boolean claimForRun(OwnerTaskId id, Instant now);

  /** One conditional UPDATE stamping {@code delivered_at} on a finished, undelivered row. True
   *  when this call won the right to send the report — the worker thread and the ingest thread's
   *  flush both start from {@code delivered_at is null}, and the WhatsApp round trip between the
   *  read and the write is exactly the window in which the owner writes "¿ya está?". */
  boolean claimForDelivery(OwnerTaskId id, Instant now);

  boolean updateRunning(OwnerTask task);
  boolean cancelActive(OwnerTaskId id, Instant now);
  int reportOffset(OwnerTaskId id);
  void advanceReport(OwnerTaskId id, int offset);
  void releaseDelivery(OwnerTaskId id, Instant claimedAt);
}
