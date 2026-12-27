package com.expressai.application.port.out;

import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence for reply tracking on emails the owner admin agent sends (spec
 *  2026-09-01-owner-mailbox-reading). */
public interface OwnerSentEmailRepository {

  void save(OwnerSentEmail email);

  Optional<OwnerSentEmail> findByMessageId(String messageId);

  /** Every bot with at least one email sent at or after {@code since} that has no reply yet —
   *  each bot listed once, regardless of how many such emails it has. */
  List<BotId> botIdsWithUnrepliedSince(Instant since);

  List<OwnerSentEmail> findUnrepliedByBotSince(BotId botId, Instant since);

  /** Replied but the owner has not been told: the alert queue, ordered oldest-reply-first
   *  (by {@code replied_at}, not {@code sent_at}) — the event that puts a row in this queue is
   *  the reply arriving, so a late reply to an old send must not jump ahead of an earlier
   *  reply to a more recent send. */
  List<OwnerSentEmail> findRepliedUnnotifiedByConversation(ConversationId conversationId);

  /** Atomically claims a row for delivery: sets {@code notified_at} ONLY if it is still null, in
   *  one conditional UPDATE, and reports whether THIS call was the one that won. Two independent
   *  readers of the same due row — {@code DetectEmailRepliesService}'s poll tick and
   *  {@code IngestIncomingWhatsappMessageService}'s ingest-side flush — can both load the row
   *  unnotified before either writes back; without this, both send the alert. Callers must call
   *  this INSTEAD of {@code OwnerSentEmail.markNotified} + {@code save}, and must skip the send
   *  entirely when it returns {@code false} — the row is already someone else's to deliver. */
  boolean tryMarkNotified(String messageId, Instant at);

  List<BotId> botIdsWithHeldReplies();
}
