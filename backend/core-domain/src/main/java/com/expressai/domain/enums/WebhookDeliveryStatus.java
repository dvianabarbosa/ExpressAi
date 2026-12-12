package com.expressai.domain.enums;

/** Lifecycle of one outbox row in {@code webhook_deliveries}. */
public enum WebhookDeliveryStatus {
  /** Waiting for its (next) delivery attempt. */
  PENDING,
  /** Received a 2xx from the endpoint. */
  DELIVERED,
  /** Exhausted all attempts; will never be retried. */
  DEAD
}
