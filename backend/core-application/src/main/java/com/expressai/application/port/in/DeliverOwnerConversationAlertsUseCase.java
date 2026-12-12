package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import java.time.Instant;

/** Coalesces pending owner conversation events into one WhatsApp digest per bot (spec
 *  2026-09-01-owner-conversation-alerts section 4) — free-form inside the owner thread's 24h
 *  window, the counts template outside it, held otherwise. Driven by a one-minute cron
 *  ({@code OwnerAlertScheduler}) and by the ingest-side {@link #flush}. */
public interface DeliverOwnerConversationAlertsUseCase {

  Result run();

  /** The owner just wrote on {@code ownerThread}, so the window is open by definition: deliver
   *  every pending event for the bot now, free-form, with no coalescing wait. Never throws. */
  void flush(Bot bot, Conversation ownerThread, Instant now);

  /** {@code digestsHeld} counts bots whose batch was due but undeliverable (window closed, no
   *  approved template) — still pending; {@code digestsFailed} counts batches claimed and then
   *  lost to a throw — consumed, never retried. Kept apart for the same reason
   *  {@code DetectEmailRepliesUseCase.Result} keeps held and failed apart. */
  record Result(
      int botsVisited, int digestsSent, int digestsHeld, int digestsFailed, int eventsExpired) {}
}
