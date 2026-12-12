package com.expressai.application.port.in;

/** Proactive reminder fan-out. Invoked by a scheduled job on a short interval (e.g. every 15
 *  minutes); the implementation decides which bots are due in their local timezone and which of
 *  their opted-in conversations still need a send today. Returns a small summary so the caller
 *  (and integration tests) can assert how many messages went out. */
public interface SendDailyRemindersUseCase {

  Result run();

  record Result(int botsConsidered, int messagesSent) {}
}
