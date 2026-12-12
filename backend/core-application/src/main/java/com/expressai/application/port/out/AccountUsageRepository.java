package com.expressai.application.port.out;

import com.expressai.domain.id.UserId;

/**
 * Per-account monthly message counter backing the plan quota. {@code period} is an ISO year-month
 * string ({@code "YYYY-MM"}) in the business zone; a new month is simply a new key, so quotas reset
 * implicitly with no scheduled job.
 */
public interface AccountUsageRepository {

  /** Messages already counted for the account in the given period (0 if none yet). */
  int currentUsage(UserId userId, String period);

  /**
   * Atomically counts one handled message for the account in the given period, creating the row on
   * first use.
   */
  void increment(UserId userId, String period);
}
