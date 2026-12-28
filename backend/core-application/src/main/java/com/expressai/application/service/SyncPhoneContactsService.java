package com.expressai.application.service;

import com.expressai.application.port.in.SyncPhoneContactsUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.service.support.PhoneNumbers;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.BotContact.Source;
import com.expressai.domain.valuetype.E164Phone;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.stereotype.Service;

/** Spec 2026-09-09-muted-contacts §5. One-way phone → platform: {@code add} (new OR edited)
 *  upserts a PHONE row — new rows arrive MUTED, an existing PHONE row only has its name
 *  refreshed (the owner's unmute survives the next edit on the phone), a MANUAL row is never
 *  touched; {@code remove} deletes only PHONE rows. Each entry is applied on its own so one bad
 *  number never drops the batch, and {@link #apply} as a whole never throws — a bot-lookup or
 *  clock failure is caught too, not just a per-entry one — because Meta's retry would only
 *  replay the same failure. */
@Service
public class SyncPhoneContactsService implements SyncPhoneContactsUseCase {

  private static final Logger log = Logger.getLogger(SyncPhoneContactsService.class.getName());

  private final BotRepository bots;
  private final BotContactRepository contacts;
  private final ConversationRepository conversations;
  private final Clock clock;

  private final ManagerNumber manager;
  private final ManagerLinks links;

  public SyncPhoneContactsService(
      BotRepository bots,
      BotContactRepository contacts,
      ConversationRepository conversations,
      Clock clock, ManagerNumber manager, ManagerLinks links) {
    this.manager = manager;
    this.links = links;
    this.bots = Objects.requireNonNull(bots, "bots");
    this.contacts = Objects.requireNonNull(contacts, "contacts");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result apply(Command command) {
    try {
      return applyInternal(command);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING,
          "[contacts] smb_app_state_sync failed for phone " + command.phoneNumberId(), ex);
      return new Result(0, command.changes().size());
    }
  }

  private Result applyInternal(Command command) {
    Optional<Bot> botOpt = bots.findByWhatsappPhoneNumberId(command.phoneNumberId());
    if (botOpt.isEmpty()) {
      return new Result(0, 0);
    }
    Bot bot = botOpt.get();
    if (!bot.phoneContactsSync()) {
      log.info("[contacts] smb_app_state_sync for bot " + bot.id().value()
          + " dropped: phone sync is off (" + command.changes().size() + " entries)");
      return new Result(0, command.changes().size());
    }
    Instant now = clock.now();
    int applied = 0;
    int skipped = 0;
    for (ContactChange change : command.changes()) {
      try {
        if (applyOne(bot, change, now)) {
          applied++;
        } else {
          skipped++;
        }
      } catch (RuntimeException ex) {
        skipped++;
        log.log(Level.WARNING, "[contacts] sync entry failed for bot " + bot.id().value(), ex);
      }
    }
    try {
      bot.markPhoneContactsSynced(now);
      bots.save(bot);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[contacts] could not stamp synced_at for bot " + bot.id().value(), ex);
    }
    return new Result(applied, skipped);
  }

  private boolean applyOne(Bot bot, ContactChange change, Instant now) {
    E164Phone phone = PhoneNumbers.toE164OrNull(change.phoneNumber());
    if (phone == null) {
      log.info("[contacts] skipped unparsable phone for bot " + bot.id().value());
      return false;
    }
    String digits = PhoneNumbers.digitsOnly(phone.value());
    String receiver = bot.whatsappPhoneNumberId().orElse(null);
    if (manager.listed(receiver) || links.protectedEvent(receiver, digits, null, null)
        || (manager.matches(receiver) && (links.byPhone(digits).isPresent() || links.otherLine(digits)))
        || digits.equals(PhoneNumbers.digitsOnly(bot.whatsappNumber().orElse(null)))
        || (bot.hasVerifiedAdminPhone() && digits.equals(bot.adminPhone().orElse(null)))) {
      return false; // the owner's own line is never a contact of the bot
    }
    Optional<BotContact> existing = contacts.find(bot.id(), phone);
    return switch (change.action()) {
      case ADD -> applyAdd(bot, phone, change, existing, now);
      case REMOVE -> applyRemove(bot, phone, existing, now);
    };
  }

  private boolean applyAdd(Bot bot, E164Phone phone, ContactChange change,
      Optional<BotContact> existing, Instant now) {
    String name = change.fullName() != null && !change.fullName().isBlank()
        ? change.fullName() : change.firstName();
    if (existing.isPresent()) {
      BotContact current = existing.get();
      if (current.source() != Source.PHONE) {
        return false; // the owner typed this one; the phone does not own it
      }
      contacts.save(current.withName(name, now));
      return true;
    }
    if (contacts.countByBotId(bot.id()) >= BotContact.MAX_PER_BOT) {
      log.info("[contacts] cap reached for bot " + bot.id().value() + "; dropping contact");
      return false;
    }
    contacts.save(BotContact.create(bot.id(), phone, name, Source.PHONE, true, now));
    ContactThreads.mute(conversations, bot.id(), phone, now);
    return true;
  }

  private boolean applyRemove(Bot bot, E164Phone phone, Optional<BotContact> existing, Instant now) {
    if (existing.isEmpty() || existing.get().source() != Source.PHONE) {
      return false;
    }
    if (existing.get().muted()) {
      ContactThreads.unmute(conversations, bot.id(), phone, now);
    }
    contacts.delete(bot.id(), phone);
    return true;
  }
}
