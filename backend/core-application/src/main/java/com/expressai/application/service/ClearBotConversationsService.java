package com.expressai.application.service;

import com.expressai.application.port.in.ClearBotConversationsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ClearBotConversationsService implements ClearBotConversationsUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;

  public ClearBotConversationsService(BotRepository bots, ConversationRepository conversations) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
  }

  @Override
  public void clear(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    conversations.deleteAllByBotId(command.botId());
  }
}
