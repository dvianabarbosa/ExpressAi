package com.expressai.application.service.support;

import com.expressai.domain.enums.ConversationChannel;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerLinks.Link;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Resolves the preferred phone for notifications separately from authority to act in a chat. */
@Component
public class OwnerLines {
  private final ManagerLinks links;
  private final ManagerNumber number;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final Clock clock;
  private final IdGenerator ids;

  public OwnerLines(ManagerLinks links, ManagerNumber number, BotRepository bots,
      ConversationRepository conversations, Clock clock, IdGenerator ids) {
    this.links = links;
    this.number = number;
    this.bots = bots;
    this.conversations = conversations;
    this.clock = clock;
    this.ids = ids;
  }

  public List<Bot> owned(UserId user) {
    return bots.findByOwner(user).stream().filter(b -> user.equals(b.ownerId()))
        .sorted(Comparator.comparing(b -> b.id().value())).toList();
  }

  public boolean current(Link link) {
    return number.available() && links.byUser(link.userId()).filter(l ->
        l.userId().equals(link.userId()) && l.phone().equals(link.phone())
            && l.verifiedAt().equals(link.verifiedAt())).isPresent();
  }

  public boolean hasPhone(Bot bot) {
    return bot.hasVerifiedAdminPhone() || account(bot).isPresent();
  }

  public Optional<Link> account(Bot bot) {
    if (!number.available()) return Optional.empty();
    return links.byUser(bot.ownerId()).filter(l -> bot.ownerId().equals(l.userId()));
  }

  public Optional<Link> manager(Bot bot, Conversation thread) {
    if (!thread.isManager() || !thread.isOwnerAdmin() || !bot.id().equals(thread.botId())) {
      return Optional.empty();
    }
    return account(bot).filter(l -> WhatsappJid.ofManager(l.phone()).equals(thread.jid()));
  }

  public Optional<Conversation> live(Bot bot) {
    if (bot.hasVerifiedAdminPhone()) {
      return bot.whatsappPhoneNumberId().isPresent()
          ? OwnerThreads.livePhone(conversations, bot) : Optional.empty();
    }
    return account(bot).flatMap(link -> open(bot, link));
  }

  public Optional<Conversation> open(Bot bot, Link link) {
    if (!bot.ownerId().equals(link.userId()) || !current(link)) {
      return Optional.empty();
    }
    WhatsappJid jid = WhatsappJid.ofManager(link.phone());
    Optional<Conversation> found = conversations.findByBotIdAndJid(bot.id(), jid);
    if (found.isEmpty()) {
      try {
        found = Optional.of(conversations.save(Conversation.startManager(
            ConversationId.of(ids.newId()), bot.id(), jid, clock.now())));
      } catch (RuntimeException race) {
        found = conversations.findByBotIdAndJid(bot.id(), jid);
        if (found.isEmpty()) throw race;
      }
    }
    return found.filter(c -> c.botId().equals(bot.id()) && c.jid().equals(jid)
        && c.isManager() && c.isOwnerAdmin());
  }

  /** Keep dashboard work on the dashboard. Never transfer work from a revoked link. */
  public Optional<Conversation> notificationTarget(Bot bot, Conversation source) {
    if (!bound(bot, source)) return Optional.empty();
    return source.isManager() && bot.hasVerifiedAdminPhone()
        ? live(bot) : Optional.of(source);
  }

  /** Reports and email replies are indexed by their originating thread. A linked employee
   * receives the assistant's notifications even if the request came through the manager. */
  public List<Conversation> notificationSources(Bot bot, Conversation target) {
    if (!number.available() || target.channel() != ConversationChannel.WHATSAPP
        || !target.isOwnerAdmin() || !bound(bot, target)) return List.of(target);
    return account(bot)
        .flatMap(l -> conversations.findByBotIdAndJid(bot.id(), WhatsappJid.ofManager(l.phone())))
        .filter(c -> manager(bot, c).isPresent())
        .map(c -> List.of(target, c)).orElse(List.of(target));
  }

  public boolean bound(Bot bot, Conversation thread) {
    if (thread.isManager()) return manager(bot, thread).isPresent();
    if (number.available() && thread.isOwnerAdmin()
        && thread.channel() == ConversationChannel.WHATSAPP) {
      return bot.id().equals(thread.botId()) && bot.whatsappPhoneNumberId().isPresent()
          && bot.hasVerifiedAdminPhone()
          && thread.jid().value().equals(bot.adminPhone().orElseThrow() + "@s.whatsapp.net");
    }
    return thread.channel() == ConversationChannel.DASHBOARD
        || bot.whatsappPhoneNumberId().isPresent();
  }

  public boolean reachable(Bot bot, Conversation thread, Instant now) {
    if (thread.isManager()) {
      return manager(bot, thread).filter(l -> l.inbound().isAfter(now.minusSeconds(86400)))
          .isPresent();
    }
    return thread.channel() == ConversationChannel.DASHBOARD
        || (bot.whatsappPhoneNumberId().isPresent() && thread.withinServiceWindow(now));
  }

  public Optional<String> waba(Bot bot, Conversation thread) {
    return thread.isManager()
        ? manager(bot, thread).map(l -> number.wabaId()).filter(id -> !id.isBlank())
        : bot.whatsappBusinessAccountId();
  }

  public static String name(Bot bot) {
    String clean = bot.name().replaceAll("[*\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", " ")
        .replaceAll(" +", " ").strip();
    return clip(clean.isBlank() ? "ExpressAi" : clean, 100);
  }

  public static String clip(String value, int limit) {
    return value.length() <= limit ? value : value.substring(0,
        Character.isHighSurrogate(value.charAt(limit - 1)) ? limit - 1 : limit);
  }

  public String prefix(Bot bot) {
    return owned(bot.ownerId()).size() > 1 ? "*" + name(bot) + "*\n" : "";
  }
}
