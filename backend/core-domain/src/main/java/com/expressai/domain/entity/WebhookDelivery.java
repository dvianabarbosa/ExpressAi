package com.expressai.domain.entity;

import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One event enqueued for one endpoint (the durable outbox row). The dispatcher claims an attempt
 * — persisting the incremented attempt count and backed-off {@code nextAttemptAt} — BEFORE
 * performing the HTTP call, so a crash mid-dispatch can at worst duplicate a delivery, never
 * tight-loop it (receivers dedupe on the delivery id).
 */
public final class WebhookDelivery {

  /** Backoff before attempt N+1, indexed by attempts already made (1-based attempt count). */
  private static final List<Duration> BACKOFF = List.of(
      Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15),
      Duration.ofHours(1), Duration.ofHours(4), Duration.ofHours(12));

  public static final int MAX_ATTEMPTS = BACKOFF.size() + 1;

  private final WebhookDeliveryId id;
  private final WebhookEndpointId endpointId;
  private final BotId botId;
  private final WebhookEventType eventType;
  private final String payloadJson;
  private final Instant createdAt;
  private WebhookDeliveryStatus status;
  private int attemptCount;
  private Instant nextAttemptAt;
  private Instant lastAttemptAt;
  private Integer lastResponseCode;
  private String lastError;
  private Instant deliveredAt;

  private WebhookDelivery(
      WebhookDeliveryId id, WebhookEndpointId endpointId, BotId botId,
      WebhookEventType eventType, String payloadJson, Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.endpointId = Objects.requireNonNull(endpointId, "endpointId");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.eventType = Objects.requireNonNull(eventType, "eventType");
    this.payloadJson = Objects.requireNonNull(payloadJson, "payloadJson");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  public static WebhookDelivery pending(
      WebhookDeliveryId id, WebhookEndpointId endpointId, BotId botId,
      WebhookEventType eventType, String payloadJson, Instant now) {
    WebhookDelivery delivery =
        new WebhookDelivery(id, endpointId, botId, eventType, payloadJson, now);
    delivery.status = WebhookDeliveryStatus.PENDING;
    delivery.attemptCount = 0;
    delivery.nextAttemptAt = now;
    return delivery;
  }

  public static WebhookDelivery rehydrate(
      WebhookDeliveryId id, WebhookEndpointId endpointId, BotId botId,
      WebhookEventType eventType, String payloadJson, WebhookDeliveryStatus status,
      int attemptCount, Instant nextAttemptAt, Instant lastAttemptAt, Integer lastResponseCode,
      String lastError, Instant createdAt, Instant deliveredAt) {
    WebhookDelivery delivery =
        new WebhookDelivery(id, endpointId, botId, eventType, payloadJson, createdAt);
    delivery.status = Objects.requireNonNull(status, "status");
    delivery.attemptCount = attemptCount;
    delivery.nextAttemptAt = nextAttemptAt;
    delivery.lastAttemptAt = lastAttemptAt;
    delivery.lastResponseCode = lastResponseCode;
    delivery.lastError = lastError;
    delivery.deliveredAt = deliveredAt;
    return delivery;
  }

  /**
   * Claims the next attempt: bumps the attempt count and schedules the backed-off retry (or DEAD
   * after {@link #MAX_ATTEMPTS}). Must be persisted before the HTTP call is made.
   */
  public void claimAttempt(Instant now) {
    if (status != WebhookDeliveryStatus.PENDING) {
      throw new IllegalStateException("cannot claim a " + status + " delivery");
    }
    attemptCount++;
    lastAttemptAt = Objects.requireNonNull(now, "now");
    if (attemptCount >= MAX_ATTEMPTS) {
      status = WebhookDeliveryStatus.DEAD;
    } else {
      nextAttemptAt = now.plus(BACKOFF.get(attemptCount - 1));
    }
  }

  /** Kills a delivery whose endpoint vanished or was disabled — no more retries. */
  public void abandon(String reason) {
    this.status = WebhookDeliveryStatus.DEAD;
    this.lastError = reason;
  }

  public void markDelivered(Instant now, int responseCode) {
    this.status = WebhookDeliveryStatus.DELIVERED;
    this.deliveredAt = Objects.requireNonNull(now, "now");
    this.lastResponseCode = responseCode;
    this.lastError = null;
  }

  public void recordFailure(Integer responseCode, String error) {
    this.lastResponseCode = responseCode;
    this.lastError = error;
  }

  public WebhookDeliveryId id() { return id; }
  public WebhookEndpointId endpointId() { return endpointId; }
  public BotId botId() { return botId; }
  public WebhookEventType eventType() { return eventType; }
  public String payloadJson() { return payloadJson; }
  public WebhookDeliveryStatus status() { return status; }
  public int attemptCount() { return attemptCount; }
  public Instant nextAttemptAt() { return nextAttemptAt; }
  public Optional<Instant> lastAttemptAt() { return Optional.ofNullable(lastAttemptAt); }
  public Optional<Integer> lastResponseCode() { return Optional.ofNullable(lastResponseCode); }
  public Optional<String> lastError() { return Optional.ofNullable(lastError); }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> deliveredAt() { return Optional.ofNullable(deliveredAt); }
}
