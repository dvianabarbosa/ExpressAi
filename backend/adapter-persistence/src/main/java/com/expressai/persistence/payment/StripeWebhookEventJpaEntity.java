package com.expressai.persistence.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Row of {@code stripe_webhook_events} — an idempotency log so we skip duplicate Stripe deliveries
 * (retries, at-least-once redelivery). PK is the Stripe-issued event id.
 */
@Entity
@Table(name = "stripe_webhook_events")
public class StripeWebhookEventJpaEntity {

  @Id
  @Column(name = "event_id", nullable = false, updatable = false, length = 191)
  private String eventId;

  @Column(name = "event_type", nullable = false, length = 127)
  private String eventType;

  @Column(name = "received_at", nullable = false)
  private Instant receivedAt;

  @Column(name = "processed_at")
  private Instant processedAt;

  protected StripeWebhookEventJpaEntity() {}

  public StripeWebhookEventJpaEntity(String eventId, String eventType, Instant receivedAt) {
    this.eventId = eventId;
    this.eventType = eventType;
    this.receivedAt = receivedAt;
  }

  public String getEventId() { return eventId; }
  public String getEventType() { return eventType; }
  public Instant getReceivedAt() { return receivedAt; }
  public Instant getProcessedAt() { return processedAt; }

  public void setProcessedAt(Instant v) { this.processedAt = v; }
}
