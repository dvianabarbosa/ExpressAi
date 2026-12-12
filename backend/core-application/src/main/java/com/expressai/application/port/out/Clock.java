package com.expressai.application.port.out;

import java.time.Instant;

/** Wall-clock abstraction so use cases stay deterministic in tests. */
public interface Clock {
  Instant now();
}
