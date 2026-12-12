package com.expressai.application.service.support;

import com.expressai.domain.id.BotId;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caps wrong admin-link codes per (bot, sender): after {@link #MAX_MISSES} six-digit misses
 * inside {@link #WINDOW}, that sender's codes are not checked until the oldest miss ages out
 * (security review 2026-11-02). A locked sender's message simply takes the customer path, so
 * the lock tells a guesser nothing. In memory, like {@code ProcessedMessageStore}: one
 * instance, and a restart only resets the count.
 */
public final class LinkCodeAttempts {

  static final int MAX_MISSES = 5;
  static final Duration WINDOW = Duration.ofHours(1);
  private static final int PRUNE_ABOVE = 10_000;

  private final ConcurrentHashMap<String, Deque<Instant>> misses = new ConcurrentHashMap<>();

  public boolean locked(BotId botId, String senderDigits, Instant now) {
    Deque<Instant> window = misses.get(key(botId, senderDigits));
    if (window == null) {
      return false;
    }
    synchronized (window) {
      dropAged(window, now);
      return window.size() >= MAX_MISSES;
    }
  }

  public void recordMiss(BotId botId, String senderDigits, Instant now) {
    if (misses.size() > PRUNE_ABOVE) {
      prune(now);
    }
    Deque<Instant> window =
        misses.computeIfAbsent(key(botId, senderDigits), k -> new ArrayDeque<>());
    synchronized (window) {
      dropAged(window, now);
      window.addLast(now);
    }
  }

  private void prune(Instant now) {
    misses.values().removeIf(window -> {
      synchronized (window) {
        dropAged(window, now);
        return window.isEmpty();
      }
    });
  }

  private static void dropAged(Deque<Instant> window, Instant now) {
    Instant cutoff = now.minus(WINDOW);
    while (!window.isEmpty() && window.peekFirst().isBefore(cutoff)) {
      window.removeFirst();
    }
  }

  private static String key(BotId botId, String senderDigits) {
    return botId.value() + ":" + senderDigits;
  }
}
