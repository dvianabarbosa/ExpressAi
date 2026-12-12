package com.expressai.application.port.out;

import java.time.Instant;

/**
 * Idempotency log for inbound Stripe webhook events. Stripe retries on non-2xx responses and may
 * occasionally deliver duplicates; the handler records every event id before doing work so a
 * retry can short-circuit instead of re-running side effects (e.g. re-sending a success message).
 */
public interface StripeWebhookEventRepository {

  /**
   * Attempts to record a freshly-received event. Returns {@code true} when the row was inserted
   * (i.e. this is the first time we've seen this event id), {@code false} when the event was
   * already recorded (duplicate delivery — caller must skip processing).
   */
  boolean recordReceived(String eventId, String eventType, Instant receivedAt);

  /** Marks an event as fully processed. Called after the handler's side effects succeed. */
  void markProcessed(String eventId, Instant processedAt);
}
