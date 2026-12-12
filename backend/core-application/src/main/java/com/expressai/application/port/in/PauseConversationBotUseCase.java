package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Pauses automated replies on a single conversation. The bot stops responding to incoming
 *  messages until {@link ResumeConversationBotUseCase} is invoked. Idempotent — pausing an
 *  already-paused conversation refreshes the {@code botPausedAt} timestamp. */
public interface PauseConversationBotUseCase {

  Conversation pause(Command command);

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
