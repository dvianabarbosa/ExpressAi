package com.expressai.application.port.in;

/** Polls every bot's mailbox (via IMAP, spec 2026-09-01-owner-mailbox-reading) for replies to
 *  emails the owner admin agent sent, and surfaces detected replies back to the owner on
 *  WhatsApp: a free-form message inside the 24h customer-service window, an approved template
 *  outside it, or held (not yet deliverable) when neither applies. Driven by a one-minute cron
 *  tick ({@code EmailReplyScheduler}). */
public interface DetectEmailRepliesUseCase {

  Result run();

  /** {@code botsChecked} counts bots whose IMAP transport was actually polled this tick;
   *  {@code repliesDetected} counts sent emails newly matched to a reply; {@code alertsSent}
   *  counts owner notifications actually delivered (free-form or template); {@code alertsHeld}
   *  counts detected-but-undeliverable replies still pending (window closed, no approved
   *  template — never notified, eligible for retry); {@code alertsFailed} counts replies whose
   *  owner was already marked notified but whose WhatsApp send then threw — consumed, not
   *  pending, and deliberately kept out of {@code alertsHeld} so that metric never conflates "will
   *  retry" with "gave up after marking done". */
  record Result(
      int botsChecked, int repliesDetected, int alertsSent, int alertsHeld, int alertsFailed) {}
}
