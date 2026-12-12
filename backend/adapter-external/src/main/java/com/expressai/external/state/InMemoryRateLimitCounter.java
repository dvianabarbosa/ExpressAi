package com.expressai.external.state;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.RateLimitCounter;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** Process-local counter, keyed by ({@code namespace}, {@code key}, UTC day). Suitable for
 *  single-instance deployments only — replace with a Redis-backed adapter when scaling out. */
@Component
public class InMemoryRateLimitCounter implements RateLimitCounter {

  private final Clock clock;
  private final ConcurrentHashMap<DayKey, AtomicLong> counts = new ConcurrentHashMap<>();

  public InMemoryRateLimitCounter(Clock clock) {
    this.clock = clock;
  }

  @Override
  public long peekToday(String namespace, String key) {
    AtomicLong c = counts.get(today(namespace, key));
    return c == null ? 0L : c.get();
  }

  @Override
  public long incrementToday(String namespace, String key) {
    return counts.computeIfAbsent(today(namespace, key), k -> new AtomicLong()).incrementAndGet();
  }

  private DayKey today(String namespace, String key) {
    return new DayKey(namespace, key, LocalDate.ofInstant(clock.now(), ZoneOffset.UTC));
  }

  private record DayKey(String namespace, String key, LocalDate day) {}
}
