package com.expressai.application.port.in;

/** Scheduler-facing entry point: dispatches every recurring announcement schedule whose local
 *  day-of-week + time has arrived and that hasn't fired yet today (per its own timezone). Invoked
 *  on the coarse reminder tick; each schedule decides for itself whether it is due, so the exact
 *  tick minute doesn't matter and restarts / missed ticks never double-send. */
public interface RunDueAnnouncementSchedulesUseCase {

  Result run();

  /** @param schedulesConsidered enabled schedules examined; @param schedulesRun schedules that were
   *  due and dispatched; @param messagesSent template messages handed to the gateway. */
  record Result(int schedulesConsidered, int schedulesRun, int messagesSent) {}
}
