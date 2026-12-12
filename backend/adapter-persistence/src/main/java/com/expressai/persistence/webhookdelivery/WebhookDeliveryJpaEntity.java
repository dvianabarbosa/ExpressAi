package com.expressai.persistence.webhookdelivery;

import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.enums.WebhookEventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "webhook_deliveries")
public class WebhookDeliveryJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "endpoint_id", nullable = false)
  private String endpointId;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Enumerated(EnumType.STRING)
  @Column(name = "event_type", nullable = false)
  private WebhookEventType eventType;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", columnDefinition = "jsonb", nullable = false)
  private String payload;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false)
  private WebhookDeliveryStatus status;

  @Column(name = "attempt_count", nullable = false)
  private int attemptCount;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column(name = "last_attempt_at")
  private Instant lastAttemptAt;

  @Column(name = "last_response_code")
  private Integer lastResponseCode;

  @Column(name = "last_error")
  private String lastError;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "delivered_at")
  private Instant deliveredAt;

  protected WebhookDeliveryJpaEntity() {}

  public WebhookDeliveryJpaEntity(
      String id, String endpointId, String botId, WebhookEventType eventType, String payload,
      Instant createdAt) {
    this.id = id;
    this.endpointId = endpointId;
    this.botId = botId;
    this.eventType = eventType;
    this.payload = payload;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getEndpointId() { return endpointId; }
  public String getBotId() { return botId; }
  public WebhookEventType getEventType() { return eventType; }
  public String getPayload() { return payload; }
  public WebhookDeliveryStatus getStatus() { return status; }
  public int getAttemptCount() { return attemptCount; }
  public Instant getNextAttemptAt() { return nextAttemptAt; }
  public Instant getLastAttemptAt() { return lastAttemptAt; }
  public Integer getLastResponseCode() { return lastResponseCode; }
  public String getLastError() { return lastError; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getDeliveredAt() { return deliveredAt; }

  public void setStatus(WebhookDeliveryStatus status) { this.status = status; }
  public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
  public void setNextAttemptAt(Instant nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }
  public void setLastAttemptAt(Instant lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; }
  public void setLastResponseCode(Integer lastResponseCode) {
    this.lastResponseCode = lastResponseCode;
  }
  public void setLastError(String lastError) { this.lastError = lastError; }
  public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
}
