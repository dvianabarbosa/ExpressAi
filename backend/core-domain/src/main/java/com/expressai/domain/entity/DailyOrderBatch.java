package com.expressai.domain.entity;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyOrderBatchId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/** The settled outcome of a bot's batch pre-order for one delivery day: a tombstone written once,
 *  at the day's order cutoff, recording the final pledged ration total and whether it reached the
 *  minimum to "open the kitchen".
 *
 *  <p>Its existence for a {@code (botId, serviceDate)} is what makes the settle job idempotent — a
 *  later tick that finds a batch already settled for the day skips it, so customers are never
 *  notified twice. {@link #opened()} captures the decision so it can be audited or surfaced
 *  without re-deriving it from the (possibly later-changed) pledge rows.
 *
 *  <p>Pay-first bots add a human step: when the day misses the minimum but customers have already
 *  PAID, the verdict is the owner's to make, not the job's — cook anyway (keep the money) or
 *  cancel (refund it). Such a batch settles as {@link #decisionPending()}; no customer is told
 *  anything until {@link #decide} flips it to its final {@code opened} value. */
public final class DailyOrderBatch {

  private final DailyOrderBatchId id;
  private final BotId botId;
  private final LocalDate serviceDate;
  private final int totalRations;
  private final int minRations;
  private boolean opened;
  private boolean decisionPending;
  private Instant decidedAt;
  private final Instant settledAt;

  private DailyOrderBatch(
      DailyOrderBatchId id,
      BotId botId,
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      boolean opened,
      boolean decisionPending,
      Instant decidedAt,
      Instant settledAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.serviceDate = Objects.requireNonNull(serviceDate, "serviceDate");
    this.totalRations = totalRations;
    this.minRations = minRations;
    this.opened = opened;
    this.decisionPending = decisionPending;
    this.decidedAt = decidedAt;
    this.settledAt = Objects.requireNonNull(settledAt, "settledAt");
  }

  /** Records the settlement decision for a delivery day. {@code opened} is the caller's computed
   *  verdict ({@code totalRations >= minRations}); it is stored verbatim rather than re-derived so
   *  the recorded outcome is stable. */
  public static DailyOrderBatch settle(
      DailyOrderBatchId id,
      BotId botId,
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      boolean opened,
      Instant settledAt) {
    return new DailyOrderBatch(
        id, botId, serviceDate, totalRations, minRations, opened, false, null, settledAt);
  }

  /** Settles a pay-first day that missed the minimum but holds paid orders: the kitchen verdict is
   *  deferred to the owner ({@link #decide}). {@code opened} starts false and customers are not
   *  notified until the decision lands. */
  public static DailyOrderBatch settlePendingDecision(
      DailyOrderBatchId id,
      BotId botId,
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      Instant settledAt) {
    return new DailyOrderBatch(
        id, botId, serviceDate, totalRations, minRations, false, true, null, settledAt);
  }

  public static DailyOrderBatch rehydrate(
      DailyOrderBatchId id,
      BotId botId,
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      boolean opened,
      boolean decisionPending,
      Instant decidedAt,
      Instant settledAt) {
    return new DailyOrderBatch(
        id, botId, serviceDate, totalRations, minRations, opened, decisionPending, decidedAt,
        settledAt);
  }

  /** The owner's verdict on a pending day: {@code cook} keeps the kitchen open below the minimum
   *  (money stays); {@code !cook} cancels the day (the caller refunds the paid orders). Throws if
   *  no decision is pending — the job-settled outcome is final. */
  public void decide(boolean cook, Instant now) {
    if (!decisionPending) {
      throw new IllegalStateException(
          "batch " + id + " (" + serviceDate + ") has no pending decision");
    }
    this.opened = cook;
    this.decisionPending = false;
    this.decidedAt = Objects.requireNonNull(now, "now");
  }

  public DailyOrderBatchId id() { return id; }
  public BotId botId() { return botId; }
  public LocalDate serviceDate() { return serviceDate; }
  public int totalRations() { return totalRations; }
  public int minRations() { return minRations; }
  public boolean opened() { return opened; }
  public boolean decisionPending() { return decisionPending; }
  public Optional<Instant> decidedAt() { return Optional.ofNullable(decidedAt); }
  public Instant settledAt() { return settledAt; }
}
