package com.expressai.application.spend;

import java.time.Instant;

/** One account's AI spend against its monthly cap, in micro-USD. {@code spentMicros} is what the
 *  instance's keys spent. {@code capMicros} is null when the account is uncapped.
 *  {@code resetsAt} is the start of next month on the spend clock. */
public record SpendBudget(String userId, String email, String language, long spentMicros,
    Long capMicros, String period, Instant resetsAt) {

  public boolean capped() {
    return capMicros != null;
  }

  public boolean reached() {
    return capped() && spentMicros >= capMicros;
  }

  /** Whole percent of the cap spent, 0 for an uncapped account or a zero cap with no spend. */
  public int percentUsed() {
    if (!capped()) {
      return 0;
    }
    if (capMicros == 0) {
      return spentMicros > 0 ? 100 : 0;
    }
    return (int) Math.min(Integer.MAX_VALUE, spentMicros * 100 / capMicros);
  }
}
