package com.expressai.persistence.manualorder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "daily_manual_orders")
public class DailyManualOrderJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "service_date", nullable = false)
  private LocalDate serviceDate;

  @Column(name = "rations", nullable = false)
  private int rations;

  @Column(name = "note", columnDefinition = "text")
  private String note;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected DailyManualOrderJpaEntity() {}

  public DailyManualOrderJpaEntity(
      String id, String botId, LocalDate serviceDate, int rations, String note, Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.serviceDate = serviceDate;
    this.rations = rations;
    this.note = note;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public LocalDate getServiceDate() { return serviceDate; }
  public int getRations() { return rations; }
  public String getNote() { return note; }
  public Instant getCreatedAt() { return createdAt; }
}
