package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OwnerTaskId;
import com.expressai.domain.valuetype.CustomerMemory;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** One goal the owner admin agent delegated to itself to run after the reply went out (spec
 *  2026-09-09-owner-background-tasks-design). Lifecycle QUEUED → RUNNING → DONE | FAILED, or
 *  CANCELLED from either active state. {@code updatedAt} is the heartbeat the stale sweep reads.
 *  Text fields are sanitised with the customer-memory rule: whitespace runs collapse, control
 *  code points drop, caps count code points. Never serialised as JSON (the JPA row is its own
 *  class), so {@link #active()} may keep a plain name. */
public class OwnerTask {

  public enum Status { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

  public static final int MAX_GOAL_LENGTH = 2000;
  public static final int MAX_PROGRESS_LENGTH = 240;

  private final OwnerTaskId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final String goal;
  private Status status;
  private String progress;
  private int rounds;
  private String report;
  private String error;
  private final Instant createdAt;
  private Instant startedAt;
  private Instant finishedAt;
  private Instant deliveredAt;
  private Instant updatedAt;

  private OwnerTask(OwnerTaskId id, BotId botId, ConversationId conversationId, String goal,
      Status status, String progress, int rounds, String report, String error,
      Instant createdAt, Instant startedAt, Instant finishedAt, Instant deliveredAt,
      Instant updatedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.goal = Objects.requireNonNull(goal, "goal");
    this.status = Objects.requireNonNull(status, "status");
    this.progress = progress;
    this.rounds = rounds;
    this.report = report;
    this.error = error;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.startedAt = startedAt;
    this.finishedAt = finishedAt;
    this.deliveredAt = deliveredAt;
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /** @throws IllegalArgumentException when the goal is blank after sanitising */
  public static OwnerTask queue(OwnerTaskId id, BotId botId, ConversationId conversationId,
      String rawGoal, Instant now) {
    String goal = CustomerMemory.sanitize(rawGoal, MAX_GOAL_LENGTH);
    if (goal == null) {
      throw new IllegalArgumentException("task goal must not be blank");
    }
    return new OwnerTask(id, botId, conversationId, goal, Status.QUEUED, null, 0, null, null,
        now, null, null, null, now);
  }

  /** Persistence-only factory: restores a row without re-validating. */
  public static OwnerTask rehydrate(OwnerTaskId id, BotId botId, ConversationId conversationId,
      String goal, Status status, String progress, int rounds, String report, String error,
      Instant createdAt, Instant startedAt, Instant finishedAt, Instant deliveredAt,
      Instant updatedAt) {
    return new OwnerTask(id, botId, conversationId, goal, status, progress, rounds, report,
        error, createdAt, startedAt, finishedAt, deliveredAt, updatedAt);
  }

  public void start(Instant now) {
    require(status == Status.QUEUED, "start");
    status = Status.RUNNING;
    startedAt = now;
    updatedAt = now;
  }

  public void noteProgress(String raw, Instant now) {
    require(status == Status.RUNNING, "noteProgress");
    progress = CustomerMemory.sanitize(raw, MAX_PROGRESS_LENGTH);
    updatedAt = now;
  }

  public void roundDone(Instant now) {
    require(status == Status.RUNNING, "roundDone");
    rounds++;
    updatedAt = now;
  }

  public void complete(String reportText, Instant now) {
    require(status == Status.RUNNING, "complete");
    status = Status.DONE;
    report = Objects.requireNonNull(reportText, "report");
    finishedAt = now;
    updatedAt = now;
  }

  public void fail(String reason, Instant now) {
    require(active(), "fail");
    status = Status.FAILED;
    error = Objects.requireNonNull(reason, "reason");
    finishedAt = now;
    updatedAt = now;
  }

  /** Nothing to deliver after a cancel, so {@code deliveredAt} is stamped too: the undelivered
   *  query must never pick a cancelled task up. */
  public void cancel(Instant now) {
    require(active(), "cancel");
    status = Status.CANCELLED;
    finishedAt = now;
    deliveredAt = now;
    updatedAt = now;
  }

  public void markDelivered(Instant now) {
    require(status == Status.DONE || status == Status.FAILED, "markDelivered");
    deliveredAt = now;
    updatedAt = now;
  }

  /** Undoes a delivery CLAIM whose send then failed, so the report is offered again on the
   *  owner's next message. {@code deliveredAt} is stamped before the send (it is what stops two
   *  threads sending the same report); a WhatsApp failure must put the row back where it was
   *  rather than leave a report marked delivered that the owner never saw. Deliberately takes no
   *  clock: this is the reversal of a write that never became a fact, not a new event. */
  public void releaseDelivery() {
    require(status == Status.DONE || status == Status.FAILED, "releaseDelivery");
    deliveredAt = null;
  }

  public boolean active() { return status == Status.QUEUED || status == Status.RUNNING; }

  /** DONE or FAILED and the owner has not been told yet. */
  public boolean undelivered() {
    return (status == Status.DONE || status == Status.FAILED) && deliveredAt == null;
  }

  private void require(boolean ok, String transition) {
    if (!ok) {
      throw new IllegalStateException("owner task " + id.value() + " cannot " + transition
          + " from " + status);
    }
  }

  public OwnerTaskId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public String goal() { return goal; }
  public Status status() { return status; }
  public Optional<String> progress() { return Optional.ofNullable(progress); }
  public int rounds() { return rounds; }
  public Optional<String> report() { return Optional.ofNullable(report); }
  public Optional<String> error() { return Optional.ofNullable(error); }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> startedAt() { return Optional.ofNullable(startedAt); }
  public Optional<Instant> finishedAt() { return Optional.ofNullable(finishedAt); }
  public Optional<Instant> deliveredAt() { return Optional.ofNullable(deliveredAt); }
  public Instant updatedAt() { return updatedAt; }
}
