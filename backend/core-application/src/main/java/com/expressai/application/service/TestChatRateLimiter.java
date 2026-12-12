package com.expressai.application.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * At most {@link #LIMIT} test chat messages per bot per rolling {@link #WINDOW} (spec
 * assistant-test-chat). In memory, like {@code LinkCodeAttempts}: correct for the single-instance
 * deployment; a scale-out needs a shared store, or each instance grants its own budget.
 */
final class TestChatRateLimiter {

  static final int LIMIT = 30;
  static final Duration WINDOW = Duration.ofMinutes(10);

  private final Map<String, Deque<Instant>> admitted = new ConcurrentHashMap<>();

  /** Admits one message for {@code botId} at {@code now}, or returns how many seconds until the
   *  oldest admitted message leaves the window. Zero means admitted. */
  long tryAdmit(String botId, Instant now) {
    Deque<Instant> times = admitted.computeIfAbsent(botId, k -> new ArrayDeque<>());
    synchronized (times) {
      Instant cutoff = now.minus(WINDOW);
      while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
        times.pollFirst();
      }
      if (times.size() >= LIMIT) {
        long wait = Duration.between(now, times.peekFirst().plus(WINDOW)).toSeconds();
        return Math.max(1, wait);
      }
      times.addLast(now);
      return 0;
    }
  }
}
