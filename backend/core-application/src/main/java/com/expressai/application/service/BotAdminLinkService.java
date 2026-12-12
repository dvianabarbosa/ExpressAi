package com.expressai.application.service;

import com.expressai.application.port.in.BotAdminLinkUseCase;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.PendingOwnerActionRepository;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/**
 * Dashboard side of the per-bot admin-link handshake: one code per bot, minted from that bot's
 * settings page and authorized against its owner. {@code status} also reports the two email
 * prerequisites (an enabled Gmail/SMTP integration on this bot, and a notification email) so
 * the UI can explain what is missing BEFORE a code is ever texted — discovering it from the
 * bot's refusal reply cost a real round trip (field report 2026-08-31).
 */
@Service
public class BotAdminLinkService implements BotAdminLinkUseCase {

  private static final Logger log = Logger.getLogger(BotAdminLinkService.class.getName());

  static final Duration CODE_TTL = Duration.ofMinutes(10);

  private final BotAdminLinkCodeRepository codes;
  private final BotRepository bots;
  private final IntegrationRepository integrations;
  private final ConversationRepository conversations;
  private final PendingOwnerActionRepository pendingOwnerActions;
  private final ExecuteOwnerActionUseCase ownerActions;
  private final OneShotReminderRepository oneShotReminders;
  private final Clock clock;
  private final OwnerTaskRepository ownerTasks;
  private final AdminLinkAlerts alerts;
  private final SecureRandom random = new SecureRandom();

  public BotAdminLinkService(
      BotAdminLinkCodeRepository codes,
      BotRepository bots,
      IntegrationRepository integrations,
      ConversationRepository conversations,
      PendingOwnerActionRepository pendingOwnerActions,
      ExecuteOwnerActionUseCase ownerActions,
      OneShotReminderRepository oneShotReminders,
      Clock clock,
      OwnerTaskRepository ownerTasks,
      AdminLinkAlerts alerts) {
    this.codes = Objects.requireNonNull(codes, "codes");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.pendingOwnerActions = Objects.requireNonNull(pendingOwnerActions, "pendingOwnerActions");
    this.ownerActions = Objects.requireNonNull(ownerActions, "ownerActions");
    this.oneShotReminders = Objects.requireNonNull(oneShotReminders, "oneShotReminders");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.ownerTasks = Objects.requireNonNull(ownerTasks, "ownerTasks");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
  }

  @Override
  public MintedCode mint(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    // WhatsApp admin access is frozen (openspec change assistant-supervisor): existing links keep
    // working, but the dashboard thread is where a new owner talks to the assistant.
    if (!bot.hasVerifiedAdminPhone()) {
      throw new com.expressai.domain.exception.AssistantConflictException("whatsapp_admin_frozen",
          "WhatsApp admin access is no longer offered. Use \"Ask about your business\" on the "
              + "assistant's page.");
    }
    Instant expiresAt = clock.now().plus(CODE_TTL);
    String code = String.format("%06d", random.nextInt(1_000_000));
    codes.put(bot.id(), code, expiresAt);
    return new MintedCode(code, expiresAt);
  }

  @Override
  public LinkStatus status(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    boolean transport = hasEmailTransport(integrations.findByBotId(bot.id()));
    boolean notificationEmail = bot.notificationEmail().isPresent();
    if (!bot.hasVerifiedAdminPhone()) {
      return new LinkStatus(false, null, null, transport, notificationEmail);
    }
    return new LinkStatus(true, mask(bot.adminPhone().orElseThrow()),
        bot.adminPhoneVerifiedAt().orElseThrow(), transport, notificationEmail);
  }

  /** Clears the phone and tears the admin context down on every OWNER_ADMIN thread of the bot
   *  (spec 2026-09-05-unlink-and-paused-visibility, v2) WITHOUT touching {@code kind}: the flag
   *  is read by metrics, collection sends, the reminder sender and the alert deliverers, so a
   *  flip would rewrite history and strand reminders and alerts (PR #120 review). Per thread:
   *  (1) every pending {@code set_owner_reminder} row is bulk-deleted — the sender fires by the
   *  sticky kind, so it would otherwise still deliver to a number that is no longer the owner's;
   *  (2) the AI context is checkpointed and the thread marked read through ONE targeted column
   *  update — the customer persona the router now sends this phone to never replays the admin
   *  transcript, and the owner's own bubbles never inflate the unread badge; no full-row save,
   *  which would clobber an in-flight owner turn's write; (3) a live YES-gated action is voided
   *  on the ledger, best-effort; (4) the thread's QUEUED or RUNNING background task is cancelled,
   *  also best-effort — a worker left running would finish and report to a number that is no
   *  longer the owner's line. Visibility of the thread is derived at read time from the live
   *  phone (the list, the paused list and the paused count), not written here.
   *
   *  <p><b>No transaction, by design.</b> core-application keeps transaction libraries off its
   *  production classpath, and a joined unit would be poisoned anyway: the ledger append inside
   *  {@code cancel} swallows its own failure, which under a REQUIRED transaction marks it
   *  rollback-only and fails the whole unlink at commit with nothing torn down. So the ORDER is
   *  the guarantee: every step is idempotent and harmless to repeat, and the phone is cleared
   *  LAST — a crash before it leaves the link intact and the owner simply clicks Unlink again. */
  @Override
  public void unlink(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    Instant now = clock.now();
    Optional<String> wasLinked =
        bot.hasVerifiedAdminPhone() ? bot.adminPhone() : Optional.empty();
    for (Conversation thread
        : conversations.findAllByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN)) {
      oneShotReminders.deletePendingByConversation(thread.id());
      conversations.checkpointAndMarkRead(thread.id(), now);
      try {
        cancelActivePendingAction(bot, thread, now);
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[admin-link] pending action cancel failed during unlink of bot "
            + bot.id().value() + " — continuing the teardown", ex);
      }
      try {
        ownerTasks.findActiveByConversation(thread.id()).ifPresent(task -> {
          task.cancel(now);
          ownerTasks.save(task);
        });
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[admin-link] background task cancel failed during unlink of bot "
            + bot.id().value() + " — continuing the teardown", ex);
      }
    }
    codes.delete(bot.id());
    bot.unlinkAdminPhone(now);
    bots.save(bot);
    wasLinked.ifPresent(phone -> alerts.unlinked(bot, phone, now));
  }

  @Override
  public void resetContext(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    Optional<Conversation> thread =
        conversations.findByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN);
    if (thread.isEmpty()) {
      return;
    }
    Conversation conversation = thread.get();
    Instant now = clock.now();
    cancelActivePendingAction(bot, conversation, now);
    conversation.resetAiContext(now);
    conversations.save(conversation);
  }

  /** A live pending action is voided through the use case, not deleted in silence: the ledger
   *  entry is the agent's only evidence of what did or did not run (prod, 2026-08-30). The
   *  owner-facing wording it returns is dropped here — this is the dashboard, not the chat.
   *  Only ACTIVE rows: an expired one is left for the next gate to record as EXPIRED, exactly
   *  as the chat router does, rather than being written up here as CANCELLED. */
  private void cancelActivePendingAction(Bot bot, Conversation conversation, Instant now) {
    Optional<PendingOwnerAction> pending =
        pendingOwnerActions.findActiveByConversation(conversation.id(), now);
    if (pending.isPresent()) {
      pendingOwnerActions.delete(conversation.id());
      ownerActions.cancel(bot, pending.get());
    }
  }

  private Bot ownedBot(UserId userId, BotId botId) {
    Bot bot = bots.findById(botId)
        .orElseThrow(() -> new com.expressai.domain.exception.BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    return bot;
  }

  /** Enabled Gmail or SMTP — the same Gmail-first-SMTP-fallback pair the ingest path's
   *  {@code emailIntegration}/{@code BotEmailSender.transportFor} twins resolve. */
  private static boolean hasEmailTransport(List<Integration> all) {
    return all.stream().anyMatch(i ->
        (i.type() == IntegrationType.GMAIL || i.type() == IntegrationType.SMTP)
            && i.isEnabled());
  }

  private static String mask(String digits) {
    int keep = Math.min(3, digits.length());
    return "•".repeat(digits.length() - keep) + digits.substring(digits.length() - keep);
  }
}
