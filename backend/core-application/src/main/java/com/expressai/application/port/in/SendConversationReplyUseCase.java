package com.expressai.application.port.in;

import com.expressai.domain.entity.Message;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

public interface SendConversationReplyUseCase {

  Message send(Command command);

  record Command(UserId requesterId, ConversationId conversationId, String content,
      BotId expectedBot) {

    public Command(UserId requesterId, ConversationId conversationId, String content) {
      this(requesterId, conversationId, content, null);
    }

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
      if (content == null || content.isBlank()) {
        throw new IllegalArgumentException("content must not be blank");
      }
    }
  }
}
