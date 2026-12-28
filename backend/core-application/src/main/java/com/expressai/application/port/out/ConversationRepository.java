package com.expressai.application.port.out;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface ConversationRepository {

  Optional<Conversation> findById(ConversationId id);

  /** The owning bot of a conversation, looked up without hydrating its messages. Used by the
   *  message-thread endpoint to authorize the caller cheaply before paging messages. */
  Optional<BotId> findBotId(ConversationId id);

  /** A single page of a conversation's messages, returned oldest→newest. {@code before} is an
   *  exclusive upper bound on {@code createdAt} for paging into older history; pass {@code null} to
   *  load the most recent page. Reads only the requested window — it does not hydrate the whole
   *  conversation aggregate. */
  List<Message> findMessages(ConversationId id, int limit, Instant before);

  /** A single message, verified to belong to the given conversation. Used by the media endpoint
   *  to resolve a bubble's storage key without hydrating the whole aggregate. */
  Optional<Message> findMessage(ConversationId id, MessageId messageId);

  Optional<Conversation> findByBotIdAndJid(BotId botId, WhatsappJid jid);

  /** The bot's admin thread, if any (a single-row lookup, so it returns the OWNER_ADMIN row
   *  despite the collection-query exclusion elsewhere in this port). Used by the email-reply
   *  detector (spec 2026-09-01-owner-mailbox-reading) to find where to deliver a reply alert.
   *
   *  <p><b>Newest wins.</b> {@code Conversation.markOwnerAdmin} is sticky, so unlinking a bot's
   *  admin phone and relinking a different number leaves two rows of the given kind for the same
   *  bot. This deliberately does not throw in that case: it returns the most recently updated
   *  matching conversation rather than an arbitrary or ambiguous one. Use
   *  {@link #findAllByBotIdAndKind} when every row matters.
   *
   *  <p>Never returns the DASHBOARD owner thread: find that one by its jid
   *  ({@code WhatsappJid.ofDashboard}). */
  Optional<Conversation> findByBotIdAndKind(BotId botId, ConversationKind kind);

  /** EVERY conversation of the given kind on a bot, newest-updated first — the collection twin
   *  of {@link #findByBotIdAndKind}, and like it deliberately able to return OWNER_ADMIN rows.
   *  Used where every owner thread matters (spec 2026-09-05-unlink-and-paused-visibility): the
   *  unlink teardown checkpoints each one, and the dashboard list shows the unlinked ones. The
   *  kind is sticky, so a relink to a different number or the V100 grandfathering can leave more
   *  than one, and a single-row lookup would miss the rest. */
  List<Conversation> findAllByBotIdAndKind(BotId botId, ConversationKind kind);

  /** The conversation that owns the given owner-assigned referral code within a bot, if any. Used
   *  by the referral deep-link interceptor to resolve a code to its referrer (Cliente A). */
  Optional<Conversation> findByBotIdAndReferralCode(BotId botId, String referralCode);

  List<Conversation> findByBotId(BotId botId);

  /** Conversations visible to the owner in the dashboard: not hidden by the operator, and
   *  either a customer thread or an OWNER_ADMIN thread whose number is not the bot's LIVE admin
   *  phone (spec 2026-09-05 v2 — the unlinked owner's thread must be visible and resumable; a
   *  linked one stays the hidden admin line). The same predicate backs {@link #findPausedByBotId}
   *  and the paused count, so the three never disagree. A hidden conversation is restored (and
   *  reappears here) the next time the contact messages us. Announcement recipients are drawn
   *  from this list too: {@code SendAnnouncementService} refuses the OWNER_ADMIN rows itself. */
  List<Conversation> findVisibleByBotId(BotId botId);

  /** Paused conversations visible to the owner (same predicate as {@link #findVisibleByBotId}),
   *  on every channel. Backs the owner's bare {@code /bot} control command, so it resumes exactly
   *  the threads the bot card's paused badge counts. Threads paused because their contact is
   *  muted (spec 2026-09-09) are not included.
   *
   *  <p>Narrower than {@link #findByBotId} in ROW COUNT, which is where the saving is: a bot with
   *  hundreds of threads and three paused ones loads three. It is not cheaper per row — the
   *  adapter's {@code toDomain} hydrates every returned conversation's full message list either
   *  way — so callers should still expect this to be proportional to the number of PAUSED
   *  threads, not free. */
  List<Conversation> findPausedByBotId(BotId botId);

  /** Conversations whose customer has opted in to receive proactive daily reminders for the
   *  given bot. Used by {@code SendDailyRemindersUseCase}. */
  List<Conversation> findOptedInForDailyReminder(BotId botId);

  /** Conversations whose customer is subscribed to the weekly meal plan (MEAL_PLANNER
   *  automation). Used by the weekly plan sender to find due subscriptions. */
  List<Conversation> findWithMealPlannerEnabled(BotId botId);

  Conversation save(Conversation conversation);

  /** Append owner bubbles without saving stale state. Apply edited facts only before a reset. */
  void saveOwnerPost(Conversation conversation);

  /** Used by UpdateBotSettings: clears conversation history when settings change (MVP parity). */
  void deleteAllByBotId(BotId botId);

  /** Opaque, ordered customer row versions for confirming a bulk clear in a bot transaction. */
  List<String> lockCustomerVersions(BotId botId);

  Optional<String> lockCustomerVersion(BotId botId, ConversationId target);

  int deleteCustomers(BotId botId);

  /** Attaches the WhatsApp Cloud API message id (wamid) returned by send to a persisted message.
   *  Called right after the send returns 200 so subsequent {@code statuses} webhook events can
   *  be correlated. No-op if the message is unknown. */
  void attachWabaMessageId(MessageId messageId, String wabaMessageId);

  /** Updates the delivery status of the message identified by its wamid. Called by the
   *  {@code statuses} webhook dispatcher. No-op if the wamid is unknown (e.g. echo of a message
   *  we never persisted, or one whose wamid attachment failed). The implementation MUST NOT
   *  downgrade a {@code READ} message back to {@code DELIVERED} — webhooks can arrive out of order.
   *  {@code failureReason} is Meta's error description for a {@code FAILED} status (nullable). */
  void updateDeliveryStatusByWabaMessageId(
      String wabaMessageId, MessageDeliveryStatus status, String failureReason);

  /** Marks a message {@code FAILED} with a reason, by message id. Used when a send is rejected
   *  synchronously by the Cloud API (so there is no wamid and no {@code statuses} webhook will ever
   *  arrive) — e.g. a template sent with the wrong number of parameters. No-op if id is unknown. */
  void markMessageFailed(MessageId messageId, String failureReason);

  /** Records that the owner viewed this thread at {@code at} (see
   *  {@link com.expressai.domain.entity.Conversation#markReadByOwner}). A direct column update —
   *  the thread view calls this on every fetch, so it must not load the whole aggregate. No-op if
   *  the conversation is unknown. */
  void markOwnerRead(ConversationId id, Instant at);

  /** The admin-phone unlink clears owner memory and stamps the AI-context
   *  checkpoint AND the owner-read marker at {@code at} on one thread, as a targeted column
   *  update in the {@link #markOwnerRead} style — never a full-row save, which would clobber an
   *  in-flight owner turn's own write of the same row. Idempotent; no-op on an unknown id;
   *  never bumps {@code updatedAt}. */
  void checkpointAndMarkRead(ConversationId id, Instant at);

  /** Erases what we hold about the counterpart on one thread, for a customer who deleted the chat
   *  or their account on the channel's side: deletes every message, clears the contact name,
   *  external username and customer memory, and hides the thread. The row itself stays, because
   *  payments, pledges and appointments reference it and are the business's own records. No-op on
   *  an unknown id. */
  void eraseCounterpartData(ConversationId id, Instant at);

  /** Compare-and-clear of the supervisor note: removes it only if it is still the one left at
   *  {@code noteAt}, as a targeted column update. A channel turn calls this once its reply is
   *  recorded, so a note left while the turn ran survives to the next one. */
  void clearSupervisorNote(ConversationId id, Instant noteAt);

  /** Stamps the dashboard owner thread's read marker, as a targeted column update. */
  void markDashboardRead(ConversationId id, Instant at);

  /** Claims the right to post the owner thread's greeting: true for exactly one caller per
   *  thread, ever, as a targeted compare-and-set on {@code owner_greeted_at}. */
  boolean claimOwnerGreeting(ConversationId id, Instant at);

  /** The bots among {@code botIds} whose dashboard owner thread holds a message other than the
   *  assistant's greeting. */
  Set<BotId> findBotsWithStartedOwnerThread(List<BotId> botIds);

  /** Unread assistant posts on each bot's dashboard owner thread; bots with none are absent. */
  Map<BotId, Integer> countOwnerUnread(List<BotId> botIds);

  /** One row per customer thread with inbound activity at/after {@code since}, newest inbound
   *  first, capped at {@code limit}. A projection, deliberately NOT a {@link Conversation}:
   *  loading the aggregate hydrates every message, which a listing must never do. Excludes
   *  OWNER_ADMIN threads like every other collection query here. */
  List<ConversationActivity> findRecentActivity(BotId botId, Instant since, int limit);

  record ConversationActivity(
      ConversationId id,
      WhatsappJid jid,
      String displayPhone,
      String contactName,
      Instant createdAt,
      Instant lastInboundAt,
      int completedOrderCount,
      boolean botPaused,
      boolean unread) {}

  /** Erase memory on manager unlink, independently of any active per-assistant link. */
  void clearManagerMemory(ConversationId id);
}
