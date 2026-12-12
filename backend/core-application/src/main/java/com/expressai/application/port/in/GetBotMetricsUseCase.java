package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/**
 * Business activity metrics for every bot the owner has, over the trailing 7 days compared with
 * the 7 days before that. Counts are conversation-grained (customers, not messages): message
 * volume is noise to an owner, while "how many customers did the bot serve, and did it need me"
 * is the value they pay for.
 */
public interface GetBotMetricsUseCase {

  /** One entry per owned bot, zero-filled when a bot had no activity. */
  List<BotMetrics> forOwner(UserId ownerId);

  /**
   * Change fields are null when there is no meaningful baseline (previous window empty), letting
   * the UI show "—" instead of a misleading +100%.
   *
   * @param newCustomers conversations started in the last 7 days
   * @param newCustomersChangePct percent change vs the previous 7 days
   * @param activeCustomers distinct customers who wrote in the last 7 days
   * @param activeCustomersChangePct percent change vs the previous 7 days
   * @param botHandledPct share (0–100) of active conversations handled without a human reply;
   *     null when there were no active conversations
   * @param botHandledChangePts percentage-point change vs the previous 7 days
   * @param pausedConversations threads paused right now (not windowed): visible customer
   *     threads plus unlinked owner threads — a paused customer is getting no replies
   */
  record BotMetrics(
      BotId botId,
      long newCustomers,
      Double newCustomersChangePct,
      long activeCustomers,
      Double activeCustomersChangePct,
      Double botHandledPct,
      Double botHandledChangePts,
      long pausedConversations) {}
}
