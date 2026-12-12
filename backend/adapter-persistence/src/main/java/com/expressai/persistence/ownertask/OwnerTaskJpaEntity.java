package com.expressai.persistence.ownertask;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "owner_tasks")
public class OwnerTaskJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "goal", nullable = false)
  private String goal;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "progress", length = 240)
  private String progress;

  @Column(name = "rounds", nullable = false)
  private int rounds;

  @Column(name = "report")
  private String report;

  @Column(name = "error")
  private String error;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "started_at")
  private Instant startedAt;

  @Column(name = "finished_at")
  private Instant finishedAt;

  @Column(name = "delivered_at")
  private Instant deliveredAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected OwnerTaskJpaEntity() {}

  public OwnerTaskJpaEntity(
      String id, String botId, String conversationId, String goal, String status,
      String progress, int rounds, String report, String error, Instant createdAt,
      Instant startedAt, Instant finishedAt, Instant deliveredAt, Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.goal = goal;
    this.status = status;
    this.progress = progress;
    this.rounds = rounds;
    this.report = report;
    this.error = error;
    this.createdAt = createdAt;
    this.startedAt = startedAt;
    this.finishedAt = finishedAt;
    this.deliveredAt = deliveredAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public String getGoal() { return goal; }
  public String getStatus() { return status; }
  public String getProgress() { return progress; }
  public int getRounds() { return rounds; }
  public String getReport() { return report; }
  public String getError() { return error; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getStartedAt() { return startedAt; }
  public Instant getFinishedAt() { return finishedAt; }
  public Instant getDeliveredAt() { return deliveredAt; }
  public Instant getUpdatedAt() { return updatedAt; }

  public void setBotId(String v) { this.botId = v; }
  public void setConversationId(String v) { this.conversationId = v; }
  public void setGoal(String v) { this.goal = v; }
  public void setStatus(String v) { this.status = v; }
  public void setProgress(String v) { this.progress = v; }
  public void setRounds(int v) { this.rounds = v; }
  public void setReport(String v) { this.report = v; }
  public void setError(String v) { this.error = v; }
  public void setCreatedAt(Instant v) { this.createdAt = v; }
  public void setStartedAt(Instant v) { this.startedAt = v; }
  public void setFinishedAt(Instant v) { this.finishedAt = v; }
  public void setDeliveredAt(Instant v) { this.deliveredAt = v; }
  public void setUpdatedAt(Instant v) { this.updatedAt = v; }
}
