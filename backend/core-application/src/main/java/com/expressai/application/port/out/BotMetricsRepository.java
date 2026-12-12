package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Read model for per-bot activity counts, aggregated in the database. */
public interface BotMetricsRepository {

  /**
   * Per-bot counts within {@code [from, to)}:
   *
   * <ul>
   *   <li>{@code newConversations} — conversations created in the window (first-time customers)
   *   <li>{@code activeConversations} — conversations with at least one customer (USER) message
   *   <li>{@code humanTouchedConversations} — conversations with a human reply in the window: an
   *       owner echo from the WhatsApp Business app or a manual panel reply
   * </ul>
   *
   * <p>Bots with no activity in the window are simply absent from the result.
   */
  List<WindowStats> windowStats(List<BotId> botIds, Instant from, Instant to);

  /** Per-bot count of threads currently paused and not hidden — customer threads plus owner
   *  threads whose number is not the bot's live admin phone, the read-time rule of
   *  {@code OwnerThreads.isUnlinkedOwnerThread} in SQL (spec 2026-09-05 v2 §4). Not windowed:
   *  a pause is a state, and a paused customer is getting no replies right now. One grouped
   *  statement; bots with nothing paused are absent. */
  Map<BotId, Long> pausedConversations(List<BotId> botIds);

  record WindowStats(
      BotId botId,
      long newConversations,
      long activeConversations,
      long humanTouchedConversations) {}
}
