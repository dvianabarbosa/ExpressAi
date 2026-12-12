package com.expressai.application.service;

import com.expressai.application.port.in.DismissSupervisionUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class DismissSupervisionService implements DismissSupervisionUseCase {

  private final ConversationRepository conversations;
  private final BotRepository bots;

  public DismissSupervisionService(ConversationRepository conversations, BotRepository bots) {
    this.conversations = Objects.requireNonNull(conversations);
    this.bots = Objects.requireNonNull(bots);
  }

  @Override
  public Conversation clearNote(UserId userId, ConversationId conversationId) {
    Conversation conversation = owned(userId, conversationId);
    conversation.supervisorNoteAt().ifPresent(conversation::clearSupervisorNoteIf);
    return conversations.save(conversation);
  }

  @Override
  public Conversation clearFlag(UserId userId, ConversationId conversationId) {
    Conversation conversation = owned(userId, conversationId);
    conversation.clearFlag();
    return conversations.save(conversation);
  }

  /** Someone else's conversation reads as missing. */
  private Conversation owned(UserId userId, ConversationId conversationId) {
    Conversation conversation = conversations.findById(conversationId)
        .orElseThrow(() -> new ConversationNotFoundException(conversationId));
    bots.findById(conversation.botId())
        .filter(b -> b.ownerId().equals(userId))
        .orElseThrow(() -> new ConversationNotFoundException(conversationId));
    return conversation;
  }
}
