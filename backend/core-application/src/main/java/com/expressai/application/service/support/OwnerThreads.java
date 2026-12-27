package com.expressai.application.service.support;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The one place an assistant's dashboard owner thread is found or created. */
@Component
public class OwnerThreads {

  private final ConversationRepository conversations;
  private final IdGenerator ids;
  private final Clock clock;

  public OwnerThreads(ConversationRepository conversations, IdGenerator ids, Clock clock) {
    this.conversations = Objects.requireNonNull(conversations);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  public Optional<Conversation> find(Bot bot) {
    return conversations.findByBotIdAndJid(bot.id(), WhatsappJid.ofDashboard(bot.id().value()));
  }

  /** The WhatsApp thread of the phone linked NOW. The OWNER_ADMIN kind is sticky, so the newest
   *  thread of that kind can belong to an unlinked or replaced phone. Never send there. */
  public static Optional<Conversation> livePhone(ConversationRepository conversations, Bot bot) {
    if (!bot.hasVerifiedAdminPhone()) {
      return Optional.empty();
    }
    WhatsappJid jid = WhatsappJid.of(bot.adminPhone().orElseThrow() + "@s.whatsapp.net");
    return conversations.findByBotIdAndJid(bot.id(), jid)
        .filter(thread -> thread.botId().equals(bot.id()) && thread.jid().equals(jid) && thread.isOwnerAdmin()
            && thread.channel() == ConversationChannel.WHATSAPP);
  }

  /** On creation the owner memory is copied once from the live WhatsApp admin thread. Needed by
   *  the supervisor too: it posts to an assistant whose owner never opened the panel. */
  public Conversation open(Bot bot) {
    Optional<Conversation> existing = find(bot);
    if (existing.isPresent()) {
      return existing.get();
    }
    Conversation thread = Conversation.startDashboard(ConversationId.of(ids.newId()), bot.id(),
        WhatsappJid.ofDashboard(bot.id().value()), clock.now());
    liveAdminThread(bot).flatMap(Conversation::customerMemory)
        .ifPresent(thread::replaceCustomerMemory);
    try {
      return conversations.save(thread);
    } catch (RuntimeException ex) {
      // The unique (bot_id, jid) lost a race with another opener: theirs is the thread.
      return find(bot).orElseThrow(() -> ex);
    }
  }

  private Optional<Conversation> liveAdminThread(Bot bot) {
    if (!bot.hasVerifiedAdminPhone()) {
      return Optional.empty();
    }
    String admin = bot.adminPhone().orElseThrow();
    return conversations.findAllByBotIdAndKind(bot.id(), ConversationKind.OWNER_ADMIN).stream()
        .filter(c -> c.channel() == ConversationChannel.WHATSAPP)
        .filter(c -> admin.equals(PhoneNumbers.digitsOnly(c.jid().value())))
        .findFirst();
  }
}
