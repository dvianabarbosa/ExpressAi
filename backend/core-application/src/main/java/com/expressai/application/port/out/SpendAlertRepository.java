package com.expressai.application.port.out;

import java.time.Instant;

/** Once-per-period guard for spend alerts ({@code spend_alerts}). */
public interface SpendAlertRepository {

  /** True when this call claimed the (account, kind, period) slot; false when it was taken. */
  boolean claim(String userId, String kind, String period, Instant at);
}
