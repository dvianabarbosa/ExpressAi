package com.expressai.application.service;

import com.expressai.application.port.in.ListBotConversationsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** See {@link ListBotConversationsUseCase}. One read: {@code findVisibleByBotId} already applies
 *  the shared visible-to-owner predicate (customer threads plus UNLINKED owner threads), so any
 *  OWNER_ADMIN row it returns is, by construction, one to label. */
@Service
public class ListBotConversationsService implements ListBotConversationsUseCase {

  private final BotRepository bots;
  private final ConversationRepository conversations;

  public ListBotConversationsService(BotRepository bots, ConversationRepository conversations) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.conversations = Objects.requireNonNull(conversations, "conversations");
  }

  @Override
  public List<Listed> list(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    return conversations.findVisibleByBotId(botId).stream()
        .map(c -> new Listed(c, c.isOwnerAdmin()))
        .toList();
  }
}
