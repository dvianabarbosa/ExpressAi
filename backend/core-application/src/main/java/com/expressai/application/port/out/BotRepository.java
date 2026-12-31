package com.expressai.application.port.out;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Optional;

public interface BotRepository {

  Optional<Bot> findById(BotId id);

  List<Bot> findByOwner(UserId ownerId);

  Optional<Bot> findByWhatsappPhoneNumberId(String phoneNumberId);

  /** The bot bound to the given WhatsApp display number (digits only, no leading '+'). Unlike
   *  {@link #findByWhatsappPhoneNumberId}, this is keyed on the human-readable number rather than
   *  the WABA {@code phone_number_id} — the only identifier an inbound voice call's SIP leg
   *  carries, since the telephony side never sees Meta's internal id. */
  Optional<Bot> findByWhatsappNumber(String whatsappNumber);

  /** Bots that have a WABA phone_number_id, no recorded register PIN, and are not yet
   *  {@code CONNECTED}. Used by the startup auto-register runner — already-connected bots are
   *  intentionally left alone so we don't churn working production numbers. */
  List<Bot> findUnregisteredWhatsappBots();

  /** Bots with the proactive daily-reminder feature toggled on. Caller (the scheduler) filters
   *  further by comparing the cron tick to each bot's local hour/minute/timezone. */
  List<Bot> findAllWithDailyReminderEnabled();

  /** Bots with the batch pre-order feature toggled on. Caller (the settle job) filters further by
   *  comparing the cron tick to each bot's order-cutoff hour/minute/timezone. */
  List<Bot> findAllWithBatchPreorderEnabled();

  /** Bots holding the given platform-provisioned capability (one of the {@code Bot.CAPABILITY_*}
   *  constants). Used by schedulers to fan out capability-gated automations — e.g. the weekly
   *  meal-plan sender over {@code MEAL_PLANNER} bots. */
  List<Bot> findAllWithCapability(String capability);

  /** The bot bound to the given Instagram professional account, if any — the inbound Instagram
   *  webhook routing key ({@code entry[].messaging[].recipient.id}). */
  Optional<Bot> findByInstagramUserId(String instagramUserId);

  /** Bots with an Instagram account connected. Used by the token-refresh scheduler. */
  List<Bot> findAllInstagramConnected();

  /** PENDING website fetches requested before {@code cutoff}, oldest first, at most 20 — the
   *  stale-fetch resubmit reads this once a minute. */
  List<Bot> findWebsiteKnowledgePendingBefore(java.time.Instant cutoff);

  /** Voice-line requests still awaiting a run (PENDING or DISABLING) made before
   *  {@code cutoff}, oldest first, at most 20 — the stale-provisioning resubmit reads this once
   *  a minute. */
  List<Bot> findVoicemailAwaitingRunBefore(java.time.Instant cutoff);

  /** Every bot bound to the given WABA. A WABA can hold several numbers, so the disconnect path
   *  reads this before unsubscribing our app from the whole account. */
  List<Bot> findByWhatsappBusinessAccountId(String wabaId);

  /** {@code CONNECTED} bots with a WABA phone number bound — the inbound-subscription health
   *  check walks these. */
  List<Bot> findAllWhatsappConnected();

  Bot save(Bot bot);

  /** Serialize draft admission with manager setup and make the insert visible to JDBC selection. */
  Bot saveDraft(Bot draft, Runnable checkLimit);

  void delete(BotId id);

  /** Clear just the verified link observed during account migration. */
  void clearAdminPhone(Bot expected);
}
