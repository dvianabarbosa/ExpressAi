package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;

/** Owner background tasks (spec 2026-09-09-owner-background-tasks-design): what the chat turn,
 *  the flush on the owner's next message and the one-minute tick call into. */
public interface OwnerTaskUseCase {

  /** Result wording is the tool result the chat agent relays; every branch starts with either
   *  "Task queued" or "Error:". */
  String start(Bot bot, Conversation ownerThread, String goal, Instant now);

  /** "Cancelled: «goal»" or "Nothing to cancel: no task is queued or running." */
  String cancel(Conversation ownerThread, Instant now);

  /** Sends every DONE/FAILED report of this thread that has not reached the owner yet. */
  int flushHeldReports(Bot bot, Conversation ownerThread, Instant now);

  /** One-minute tick: re-submit stale QUEUED rows, fail stale RUNNING rows and tell the owner. */
  Tick resubmitAndSweep(Instant now);

  record Tick(int resubmitted, int swept) {}
}
