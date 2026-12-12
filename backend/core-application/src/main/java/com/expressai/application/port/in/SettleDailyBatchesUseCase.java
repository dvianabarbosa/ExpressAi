package com.expressai.application.port.in;

/** Settles each batch-pre-order bot's delivery day once its order cutoff has passed: tallies the
 *  day's pledged rations, records whether the kitchen opened, and notifies every pledger of the
 *  outcome (confirmed, or "we didn't reach the minimum"). The scheduler calls {@link #run()} on a
 *  short tick; settlement is idempotent per bot per day, so repeated ticks notify exactly once. */
public interface SettleDailyBatchesUseCase {

  Result run();

  record Result(int botsConsidered, int batchesSettled, int notificationsSent) {}
}
