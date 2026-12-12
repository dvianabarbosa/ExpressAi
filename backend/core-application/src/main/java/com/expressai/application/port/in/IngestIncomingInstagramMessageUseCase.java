package com.expressai.application.port.in;

/** Processes a single inbound Instagram DM arriving via the Instagram webhook. The deliberately
 *  lean sibling of {@link IngestIncomingWhatsappMessageUseCase}: dedup, reply gating, conversation
 *  persistence, plan limits, AI dispatch and the outbound reply — none of the WhatsApp-only
 *  features (templates, Flows, catalog, buttons, referral, coexistence). */
public interface IngestIncomingInstagramMessageUseCase {

  IngestResult ingest(Command command);

  /** {@code recipientIgUserId} is the connected professional account's IG id (the routing key,
   *  webhook {@code recipient.id}); {@code senderIgsid} is the customer's Instagram-scoped id
   *  ({@code sender.id}). {@code text} is null for non-text messages (attachments, reactions) —
   *  those are recorded as a placeholder bubble without an AI reply. */
  record Command(String recipientIgUserId, String messageId, String senderIgsid, String text) {}

  enum IngestResult {
    REPLIED,
    /** Non-text inbound (attachment/story reply): persisted as a placeholder, no AI reply. */
    RECORDED_ONLY,
    IGNORED_DUPLICATE,
    IGNORED_NO_BOT,
    IGNORED_NO_CONTENT,
    /** The bot's reply mode is not ALL. WhatsApp's whitelist/self-only modes are phone-number
     *  based and cannot apply to Instagram-scoped ids, so anything but ALL records the inbound
     *  without replying. */
    IGNORED_REPLY_MODE,
    IGNORED_BOT_PAUSED,
    DAILY_LIMIT_NOTIFIED,
    DAILY_LIMIT_SILENT,
    MONTHLY_LIMIT_NOTIFIED,
    MONTHLY_LIMIT_SILENT,
    /** Over the monthly AI spend cap (spec 2026-10-06-spend-cap); this conversation was told. */
    SPEND_CAP_NOTIFIED,
    /** Over the spend cap and already told this month: recorded only. */
    SPEND_CAP_SILENT
  }
}
