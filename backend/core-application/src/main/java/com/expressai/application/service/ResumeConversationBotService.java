package com.expressai.application.service;

import com.expressai.application.port.in.ResumeConversationBotUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ResumeConversationBotService implements ResumeConversationBotUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final Clock clock;
  private final BotContactRepository contacts;

  public ResumeConversationBotService(
      ConversationRepository conversations, BotRepository bots, Clock clock,
      BotContactRepository contacts) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.contacts = Objects.requireNonNull(contacts, "contacts");
  }

  @Override
  public Conversation resume(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    Instant now = clock.now();
    // Spec 2026-09-09 §3: the mute list is the only source of truth. Resuming a thread that is
    // paused because its contact is muted must unmute the contact, or the very next message
    // re-silences it and the owner cannot see why.
    if (conversation.isPausedByContact() && conversation.channel() == com.expressai.domain.enums.ConversationChannel.WHATSAPP) {
      contacts.find(bot.id(), conversation.jid().toE164())
          .filter(BotContact::muted)
          .ifPresent(c -> contacts.save(c.withMuted(false, now)));
    }
    conversation.resumeBot(now);
    return conversations.save(conversation);
  }
}
