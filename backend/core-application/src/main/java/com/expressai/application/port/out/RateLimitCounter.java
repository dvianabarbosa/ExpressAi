package com.expressai.application.port.out;

/**
 * Per-day counter used by guardrails (max emails/events per bot per day).
 * The implementation is responsible for resetting at day boundaries.
 */
public interface RateLimitCounter {

  /** @return current count for ({@code namespace}, {@code key}, today) without incrementing. */
  long peekToday(String namespace, String key);

  /** Increments and returns the new count. */
  long incrementToday(String namespace, String key);
}
