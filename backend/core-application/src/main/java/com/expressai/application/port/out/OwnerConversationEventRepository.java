package com.expressai.application.port.out;

import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.List;

/** Queue + ledger for owner conversation alerts (spec 2026-09-01-owner-conversation-alerts). */
public interface OwnerConversationEventRepository {

  void save(OwnerConversationEvent event);

  /** Every bot with at least one unclaimed event, each listed once. */
  List<BotId> botIdsWithPending();

  /** Unclaimed events for the bot, oldest first. */
  List<OwnerConversationEvent> findPendingByBot(BotId botId);

  /** The bot's most recent events regardless of claim state, newest first: the agent's
   *  bot_context activity block. */
  List<OwnerConversationEvent> findRecentByBot(BotId botId, Instant since, int limit);

  /** Atomically claims one event for delivery: sets {@code notified_at} ONLY if still null and
   *  reports whether THIS call won. The worker tick and the ingest-side flush can both read the
   *  same pending row; whoever loses must skip the send entirely (same contract as
   *  {@link OwnerSentEmailRepository#tryMarkNotified}). */
  boolean tryClaim(String id, Instant at);

  /** Records how a claimed batch ended. Ids that are not claimed are left untouched. */
  void setOutcome(List<String> ids, OwnerConversationEvent.Outcome outcome);
}
