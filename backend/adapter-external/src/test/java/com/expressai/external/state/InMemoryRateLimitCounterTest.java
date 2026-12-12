package com.expressai.external.state;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.RateLimitCounter;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class InMemoryRateLimitCounterTest {

  @Test
  void peekIsZeroBeforeAnyIncrement() {
    RateLimitCounter counter = new InMemoryRateLimitCounter(fixed("2026-04-28T10:00:00Z"));
    assertThat(counter.peekToday("ns", "key")).isZero();
  }

  @Test
  void incrementsAreAggregatedPerKey() {
    InMemoryRateLimitCounter counter = new InMemoryRateLimitCounter(fixed("2026-04-28T10:00:00Z"));

    assertThat(counter.incrementToday("emails", "bot1")).isEqualTo(1L);
    assertThat(counter.incrementToday("emails", "bot1")).isEqualTo(2L);
    assertThat(counter.incrementToday("emails", "bot1")).isEqualTo(3L);

    assertThat(counter.peekToday("emails", "bot1")).isEqualTo(3L);
    assertThat(counter.peekToday("emails", "bot2")).isZero();
    assertThat(counter.peekToday("events", "bot1")).isZero();
  }

  @Test
  void countersResetAtUtcDayBoundary() {
    AdjustableClock clock = new AdjustableClock(Instant.parse("2026-04-28T23:59:00Z"));
    InMemoryRateLimitCounter counter = new InMemoryRateLimitCounter(clock);

    counter.incrementToday("emails", "bot1");
    counter.incrementToday("emails", "bot1");
    assertThat(counter.peekToday("emails", "bot1")).isEqualTo(2L);

    clock.setNow(Instant.parse("2026-04-29T00:01:00Z"));

    assertThat(counter.peekToday("emails", "bot1")).isZero();
    assertThat(counter.incrementToday("emails", "bot1")).isEqualTo(1L);
  }

  private static Clock fixed(String iso) {
    Instant t = Instant.parse(iso);
    return () -> t;
  }

  private static class AdjustableClock implements Clock {
    private volatile Instant now;

    AdjustableClock(Instant initial) {
      this.now = initial;
    }

    void setNow(Instant t) {
      this.now = t;
    }

    @Override
    public Instant now() {
      return now;
    }
  }
}
