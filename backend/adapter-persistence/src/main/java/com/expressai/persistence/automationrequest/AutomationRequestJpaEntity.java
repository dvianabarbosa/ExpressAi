package com.expressai.persistence.automationrequest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "automation_requests")
public class AutomationRequestJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false, length = 64)
  private String botId;

  @Column(name = "requester_id", nullable = false, length = 64)
  private String requesterId;

  @Column(name = "bot_category", nullable = false, length = 32)
  private String botCategory;

  @Column(name = "description", nullable = false)
  private String description;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected AutomationRequestJpaEntity() {}

  public AutomationRequestJpaEntity(
      String id, String botId, String requesterId, String botCategory, String description,
      String status, Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.requesterId = requesterId;
    this.botCategory = botCategory;
    this.description = description;
    this.status = status;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getRequesterId() { return requesterId; }
  public String getBotCategory() { return botCategory; }
  public String getDescription() { return description; }
  public String getStatus() { return status; }
  public Instant getCreatedAt() { return createdAt; }
}
