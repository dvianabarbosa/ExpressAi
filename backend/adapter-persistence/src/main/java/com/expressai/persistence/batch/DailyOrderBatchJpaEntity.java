package com.expressai.persistence.batch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "daily_order_batches")
public class DailyOrderBatchJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "service_date", nullable = false)
  private LocalDate serviceDate;

  @Column(name = "total_rations", nullable = false)
  private int totalRations;

  @Column(name = "min_rations", nullable = false)
  private int minRations;

  @Column(name = "opened", nullable = false)
  private boolean opened;

  @Column(name = "decision_pending", nullable = false)
  private boolean decisionPending;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "settled_at", nullable = false)
  private Instant settledAt;

  protected DailyOrderBatchJpaEntity() {}

  public DailyOrderBatchJpaEntity(
      String id,
      String botId,
      LocalDate serviceDate,
      int totalRations,
      int minRations,
      boolean opened,
      boolean decisionPending,
      Instant decidedAt,
      Instant settledAt) {
    this.id = id;
    this.botId = botId;
    this.serviceDate = serviceDate;
    this.totalRations = totalRations;
    this.minRations = minRations;
    this.opened = opened;
    this.decisionPending = decisionPending;
    this.decidedAt = decidedAt;
    this.settledAt = settledAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public LocalDate getServiceDate() { return serviceDate; }
  public int getTotalRations() { return totalRations; }
  public int getMinRations() { return minRations; }
  public boolean isOpened() { return opened; }
  public boolean isDecisionPending() { return decisionPending; }
  public Instant getDecidedAt() { return decidedAt; }
  public Instant getSettledAt() { return settledAt; }

  public void setOpened(boolean v) { this.opened = v; }
  public void setDecisionPending(boolean v) { this.decisionPending = v; }
  public void setDecidedAt(Instant v) { this.decidedAt = v; }
}
