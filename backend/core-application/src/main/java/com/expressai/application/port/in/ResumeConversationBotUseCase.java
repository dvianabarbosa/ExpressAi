package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Resumes automated replies on a previously-paused conversation. Idempotent. */
public interface ResumeConversationBotUseCase {

  Conversation resume(Command command);

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
