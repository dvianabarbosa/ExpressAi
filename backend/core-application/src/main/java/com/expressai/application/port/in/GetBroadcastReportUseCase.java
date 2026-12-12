package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;

/** Read side of the announcement feature: the campaign list and the per-recipient delivery report
 *  ("who read it or not"). */
public interface GetBroadcastReportUseCase {

  /** Campaign summaries for a bot, most recent first. */
  List<Summary> list(UserId requesterId, BotId botId);

  /** Full per-recipient report for one campaign. */
  Report report(UserId requesterId, BotId botId, BroadcastId broadcastId);

  record Summary(
      String broadcastId,
      String templateName,
      String language,
      Instant createdAt,
      int total,
      int sent,
      int delivered,
      int read,
      int failed) {}

  record Report(
      String broadcastId,
      String templateName,
      String language,
      Instant createdAt,
      int total,
      int sent,
      int delivered,
      int read,
      int failed,
      List<RecipientRow> recipients) {}

  /** @param label the contact's display label (displayPhone, else E164, else stored JID).
   *  @param status one of SENT/DELIVERED/READ/FAILED. */
  record RecipientRow(
      String conversationId, String label, String status, String failureReason) {}
}
