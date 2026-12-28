package com.expressai.application.service;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.in.BotAdminLinkUseCase;
import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotChangeLock;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.AccountSecurityNotifier;
import com.expressai.application.service.support.ProposalDecisions;
import com.expressai.application.service.support.OwnerPhoneTeardown;
import com.expressai.application.service.support.AdminLinkAlerts;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Dashboard side of the per-bot admin-link handshake. */
@Service
public class BotAdminLinkService implements BotAdminLinkUseCase {

  static final Duration CODE_TTL = Duration.ofMinutes(10);

  private final BotChangeLock changes;
  private final ManagerNumber manager;
  private final BotAdminLinkCodeRepository codes;
  private final BotRepository bots;
  private final AccountSecurityNotifier notifier;
  private final ConversationRepository conversations;
  private final ProposalDecisions decisions;
  private final Clock clock;
  private final OwnerPhoneTeardown teardown;
  private final AdminLinkAlerts alerts;
  private final SecureRandom random = new SecureRandom();

  public BotAdminLinkService(
      BotAdminLinkCodeRepository codes,
      BotRepository bots,
      AccountSecurityNotifier notifier,
      ConversationRepository conversations,
      ProposalDecisions decisions,
      Clock clock,
      OwnerPhoneTeardown teardown,
      AdminLinkAlerts alerts, ManagerNumber manager, BotChangeLock changes) {
    this.changes = changes;
    this.manager = manager;
    this.codes = Objects.requireNonNull(codes, "codes");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.notifier = Objects.requireNonNull(notifier);
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.decisions = Objects.requireNonNull(decisions);
    this.clock = Objects.requireNonNull(clock, "clock");
    this.teardown = Objects.requireNonNull(teardown, "teardown");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
  }

  @Override
  public MintedCode mint(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    if (manager.serves(userId, bots)) {
      throw new AssistantConflictException("manager_available", "Use the account link.");
    }
    if (!bot.isWhatsappConnected()) {
      throw new AssistantConflictException("whatsapp_not_connected", "Connect WhatsApp first.");
    }
    if (bot.inboundRelayOnly()) {
      throw new AssistantConflictException("relay_only", "Disable relay-only mode first.");
    }
    if (!notifier.available()) {
      throw new AssistantConflictException("confirmation_email_unavailable",
          "The operator must enable platform email first.");
    }
    Instant expiresAt = clock.now().plus(CODE_TTL);
    String code = String.format("%06d", random.nextInt(1_000_000));
    codes.put(bot.id(), code, expiresAt);
    return new MintedCode(code, expiresAt);
  }

  @Override
  public LinkStatus status(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    boolean linked = bot.hasVerifiedAdminPhone();
    return new LinkStatus(linked, linked ? mask(bot.adminPhone().orElseThrow()) : null,
        linked ? bot.adminPhoneVerifiedAt().orElseThrow() : null, bot.isWhatsappConnected(),
        bot.inboundRelayOnly(), notifier.available());
  }

  /** Tears the admin context down on every WhatsApp owner thread, then clears the phone last so
   *  an interrupted unlink can be retried (spec 2026-09-05-unlink-and-paused-visibility). */
  @Override
  public void unlink(UserId userId, BotId botId) {
    Instant now = clock.now();
    var previous = new java.util.concurrent.atomic.AtomicReference<String>();
    Bot bot = changes.during(botId, () -> {
      Bot current = ownedBot(userId, botId);
      if (current.hasVerifiedAdminPhone()) current.adminPhone().ifPresent(previous::set);
      teardown.run(current, now);
      codes.delete(botId);
      current.unlinkAdminPhone(now);
      bots.save(current);
      return current;
    });
    if (previous.get() != null) alerts.unlinked(bot, previous.get(), now);
  }

  @Override
  public void resetContext(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    Optional<Conversation> thread = bot.hasVerifiedAdminPhone()
        ? conversations.findByBotIdAndJid(bot.id(),
            WhatsappJid.of(bot.adminPhone().orElseThrow() + "@s.whatsapp.net"))
        : conversations.findByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN);
    if (thread.isEmpty()) return;
    Conversation conversation = thread.get();
    if (!conversation.isOwnerAdmin() || conversation.channel() != ConversationChannel.WHATSAPP) {
      return;
    }
    Instant now = clock.now();
    decisions.declineWhatsapp(bot, conversation, now);
    conversation.resetAiContext(now);
    conversations.save(conversation);
  }

  private Bot ownedBot(UserId userId, BotId botId) {
    Bot bot = bots.findById(botId)
        .orElseThrow(() -> new com.expressai.domain.exception.BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    return bot;
  }

  private static String mask(String digits) {
    int keep = Math.min(3, digits.length());
    return "•".repeat(digits.length() - keep) + digits.substring(digits.length() - keep);
  }
}
