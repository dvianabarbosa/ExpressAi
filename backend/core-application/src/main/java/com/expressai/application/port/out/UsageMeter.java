package com.expressai.application.port.out;

import com.expressai.application.spend.UsageRecord;

/** Where every paid gateway reports what a call consumed. Implementations never throw: losing a
 *  usage row is acceptable, failing the customer reply it measured is not. */
public interface UsageMeter {

  void record(UsageRecord usage);

  /** Called by a gateway BEFORE a paid call: throws
   *  {@link com.expressai.application.spend.SpendCapReachedException} when the thread's bot is
   *  over its account's monthly spend cap (spec 2026-10-06-spend-cap). The only method here that
   *  may throw, and only that exception. */
  default void admit() {}

  /** For tests and gateways built without metering. */
  UsageMeter NOOP = usage -> {};
}
