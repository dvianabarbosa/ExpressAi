package com.expressai.external.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SystemClockTest {

  @Test
  void nowReturnsCurrentInstant() {
    Clock clock = new SystemClock();
    Instant before = Instant.now();

    Instant now = clock.now();

    Instant after = Instant.now();
    assertThat(now).isBetween(before, after);
  }
}
