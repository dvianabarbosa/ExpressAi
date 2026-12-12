package com.expressai.application.service;

import com.expressai.application.port.in.BotContactsUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.CoexistenceSyncException;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.WhatsappCoexistenceGateway;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Spec 2026-09-09-muted-contacts §3, §5–§7: the owner's side of the contact directory. */
@Service
public class BotContactsService implements BotContactsUseCase {

  private static final Logger log = Logger.getLogger(BotContactsService.class.getName());

  private final BotRepository bots;
  private final BotContactRepository contacts;
  private final ConversationRepository conversations;
  private final WhatsappCoexistenceGateway coexistence;
  private final Clock clock;

  public BotContactsService(
      BotRepository bots,
      BotContactRepository contacts,
      ConversationRepository conversations,
      WhatsappCoexistenceGateway coexistence,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.contacts = Objects.requireNonNull(contacts, "contacts");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.coexistence = Objects.requireNonNull(coexistence, "coexistence");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Directory list(UserId userId, BotId botId) {
    Bot bot = ownedBot(userId, botId);
    return new Directory(contacts.findByBotId(bot.id()), bot.phoneContactsSync(),
        bot.phoneContactsSyncedAt().orElse(null), bot.isCoexistence());
  }

  @Override
  public BotContact add(UserId userId, BotId botId, String phone, String name) {
    Bot bot = ownedBot(userId, botId);
    E164Phone parsed = parse(phone);
    String digits = PhoneNumbers.digitsOnly(parsed.value());
    if (digits.equals(PhoneNumbers.digitsOnly(bot.whatsappNumber().orElse(null)))) {
      throw new IllegalArgumentException("That is the bot's own number");
    }
    if (bot.hasVerifiedAdminPhone() && digits.equals(bot.adminPhone().orElse(null))) {
      throw new IllegalArgumentException("That is this bot's admin number");
    }
    if (contacts.find(bot.id(), parsed).isPresent()) {
      throw new IllegalStateException("Contact already exists: " + parsed.value());
    }
    if (contacts.countByBotId(bot.id()) >= BotContact.MAX_PER_BOT) {
      throw new IllegalStateException(
          "This bot already has " + BotContact.MAX_PER_BOT + " contacts");
    }
    Instant now = clock.now();
    BotContact created = BotContact.create(bot.id(), parsed, name, Source.MANUAL, true, now);
    contacts.save(created);
    muteThread(bot, parsed, now);
    return created;
  }

  @Override
  public BotContact update(UserId userId, BotId botId, String phone, Boolean muted, String name) {
    Bot bot = ownedBot(userId, botId);
    E164Phone parsed = parse(phone);
    BotContact current = contacts.find(bot.id(), parsed)
        .orElseThrow(() -> new IllegalArgumentException("No such contact: " + parsed.value()));
    Instant now = clock.now();
    BotContact next = current;
    if (name != null) {
      next = next.withName(name, now);
    }
    if (muted != null && muted != current.muted()) {
      next = next.withMuted(muted, now);
    }
    contacts.save(next);
    if (muted != null && muted != current.muted()) {
      if (muted) {
        muteThread(bot, parsed, now);
      } else {
        unmuteThread(bot, parsed, now);
      }
    }
    return next;
  }

  @Override
  public void delete(UserId userId, BotId botId, String phone) {
    Bot bot = ownedBot(userId, botId);
    E164Phone parsed = parse(phone);
    Optional<BotContact> current = contacts.find(bot.id(), parsed);
    if (current.isEmpty()) {
      return;
    }
    Instant now = clock.now();
    if (current.get().muted()) {
      unmuteThread(bot, parsed, now);
    }
    contacts.delete(bot.id(), parsed);
  }

  @Override
  public PhoneSyncResult setPhoneSync(UserId userId, BotId botId, boolean enabled) {
    Bot bot = ownedBot(userId, botId);
    if (enabled && !bot.isCoexistence()) {
      throw new IllegalStateException("Phone contact sync needs a coexistence number");
    }
    bot.setPhoneContactsSync(enabled, clock.now());
    bots.save(bot);
    if (!enabled) {
      return new PhoneSyncResult(false, false, null);
    }
    String phoneNumberId = bot.whatsappPhoneNumberId().orElse(null);
    if (phoneNumberId == null) {
      return new PhoneSyncResult(true, false, "No WhatsApp number attached");
    }
    try {
      coexistence.requestContactSync(phoneNumberId);
      return new PhoneSyncResult(true, true, null);
    } catch (CoexistenceSyncException ex) {
      // Expected on any bot onboarded before this feature: Meta allows the full pull once per
      // onboarding. New and edited contacts still arrive; the card explains the workaround.
      log.log(Level.INFO, "[contacts] full sync refused for bot " + bot.id().value() + ": "
          + ex.getMessage());
      return new PhoneSyncResult(true, false, ex.getMessage());
    }
  }

  /** Pauses the number's existing thread with the contact flag (decision 4: live edits apply
   *  now, not on the next message). Shared with the phone sync via {@link ContactThreads}. */
  private void muteThread(Bot bot, E164Phone phone, Instant now) {
    ContactThreads.mute(conversations, bot.id(), phone, now);
  }

  /** Resumes ONLY a thread paused by the contact flag; a handoff or manual pause is the
   *  operator's and stays. Shared with the phone sync via {@link ContactThreads}. */
  private void unmuteThread(Bot bot, E164Phone phone, Instant now) {
    ContactThreads.unmute(conversations, bot.id(), phone, now);
  }

  static WhatsappJid jidOf(E164Phone phone) {
    return WhatsappJid.of(PhoneNumbers.digitsOnly(phone.value()) + "@s.whatsapp.net");
  }

  private static E164Phone parse(String raw) {
    E164Phone parsed = PhoneNumbers.toE164OrNull(raw);
    if (parsed == null) {
      throw new IllegalArgumentException(
          "phone must be in E.164 format (e.g. +34600111222): \"" + raw + "\"");
    }
    return parsed;
  }

  private Bot ownedBot(UserId userId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    return bot;
  }
}
