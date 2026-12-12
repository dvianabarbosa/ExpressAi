package com.expressai.application.service;

import com.expressai.application.port.in.PauseConversationBotUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.ConversationNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class PauseConversationBotService implements PauseConversationBotUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final Clock clock;

  public PauseConversationBotService(
      ConversationRepository conversations, BotRepository bots, Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Conversation pause(Command command) {
    Conversation conversation = conversations.findById(command.conversationId())
        .orElseThrow(() -> new ConversationNotFoundException(command.conversationId()));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new BotNotFoundException(conversation.botId()));
    bot.assertOwnedBy(command.requesterId());

    conversation.pauseBot(clock.now());
    return conversations.save(conversation);
  }
}
