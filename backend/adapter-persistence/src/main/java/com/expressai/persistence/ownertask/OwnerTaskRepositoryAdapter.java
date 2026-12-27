package com.expressai.persistence.ownertask;

import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OwnerTaskId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OwnerTaskRepositoryAdapter implements OwnerTaskRepository {

  private static final List<String> ACTIVE = List.of("QUEUED", "RUNNING");
  private static final List<String> FINISHED = List.of("DONE", "FAILED");

  private final JpaOwnerTaskRepository jpa;

  public OwnerTaskRepositoryAdapter(JpaOwnerTaskRepository jpa) {
    this.jpa = jpa;
  }

  /** Runs in its own transaction ({@code REQUIRES_NEW}), matching
   *  {@code VoiceCallRepositoryAdapter#save}: a losing insert's rollback on the
   *  {@code owner_tasks_one_active_per_thread} partial-unique-index (two `queue` calls racing on
   *  the same thread) must not poison an outer transaction the caller may be running in.
   *
   *  <p>Uses {@code saveAndFlush}, not {@code save}: {@code OwnerTaskJpaEntity}'s id is
   *  client-assigned (no {@code @GeneratedValue}), so a plain {@code save} only queues the
   *  insert/update in the persistence context — Hibernate would not actually send it to
   *  Postgres, and so would not surface the constraint violation, until the surrounding
   *  transaction commits, which happens after this method has already returned. */
  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void save(OwnerTask task) {
    jpa.saveAndFlush(toRow(task));
  }

  @Override
  public Optional<OwnerTask> findById(OwnerTaskId id) {
    return jpa.findById(id.value()).map(OwnerTaskRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<OwnerTask> findActiveByConversation(ConversationId id) {
    return jpa.findFirstByConversationIdAndStatusIn(id.value(), ACTIVE)
        .map(OwnerTaskRepositoryAdapter::toDomain);
  }

  @Override
  public List<OwnerTask> findRecentByConversation(ConversationId id, int limit) {
    return jpa.findByConversationIdOrderByCreatedAtDesc(id.value(), Limit.of(limit)).stream()
        .map(OwnerTaskRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<OwnerTask> findUndeliveredByConversation(ConversationId id) {
    return jpa
        .findByConversationIdAndStatusInAndDeliveredAtIsNullOrderByFinishedAtAsc(
            id.value(), FINISHED)
        .stream()
        .map(OwnerTaskRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<OwnerTask> findQueuedBefore(Instant cutoff, int limit) {
    return jpa
        .findByStatusAndCreatedAtLessThanOrderByCreatedAtAsc("QUEUED", cutoff, Limit.of(limit))
        .stream()
        .map(OwnerTaskRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<OwnerTask> findRunningStaleBefore(Instant heartbeatCutoff, int limit) {
    return jpa
        .findByStatusAndUpdatedAtLessThanOrderByUpdatedAtAsc(
            "RUNNING", heartbeatCutoff, Limit.of(limit))
        .stream()
        .map(OwnerTaskRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public boolean claimForRun(OwnerTaskId id, Instant now) {
    return jpa.claim(id.value(), now) == 1;
  }

  @Override
  @Transactional
  public boolean claimForDelivery(OwnerTaskId id, Instant now) {
    return jpa.claimDelivery(id.value(), now) == 1;
  }

  static OwnerTaskJpaEntity toRow(OwnerTask task) {
    return new OwnerTaskJpaEntity(
        task.id().value(),
        task.botId().value(),
        task.conversationId().value(),
        task.goal(),
        task.status().name(),
        task.progress().orElse(null),
        task.rounds(),
        task.report().orElse(null),
        task.error().orElse(null),
        task.createdAt(),
        task.startedAt().orElse(null),
        task.finishedAt().orElse(null),
        task.deliveredAt().orElse(null),
        task.updatedAt());
  }

  static OwnerTask toDomain(OwnerTaskJpaEntity row) {
    return OwnerTask.rehydrate(
        OwnerTaskId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getGoal(),
        OwnerTask.Status.valueOf(row.getStatus()),
        row.getProgress(),
        row.getRounds(),
        row.getReport(),
        row.getError(),
        row.getCreatedAt(),
        row.getStartedAt(),
        row.getFinishedAt(),
        row.getDeliveredAt(),
        row.getUpdatedAt());
  }

  @Override @Transactional
  public boolean updateRunning(OwnerTask task) {
    return jpa.updateRunning(task.id().value(), task.status().name(), task.rounds(),
        task.progress().orElse(null), task.report().orElse(null), task.error().orElse(null),
        task.finishedAt().orElse(null), task.updatedAt()) == 1;
  }

  @Override @Transactional
  public boolean cancelActive(OwnerTaskId id, Instant now) {
    return jpa.cancelActive(id.value(), now) == 1;
  }

  @Override
  public int reportOffset(OwnerTaskId id) {
    return jpa.reportOffset(id.value());
  }

  @Override @Transactional
  public void advanceReport(OwnerTaskId id, int offset) {
    if (jpa.advanceReport(id.value(), offset) != 1) throw new IllegalStateException("lost claim");
  }

  @Override @Transactional
  public void releaseDelivery(OwnerTaskId id, Instant claimedAt) {
    jpa.releaseDelivery(id.value(), claimedAt);
  }
}
