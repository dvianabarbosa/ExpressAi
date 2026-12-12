package com.expressai.application.port.in;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import java.util.Optional;

/** Streams a chat message's archived media (photo/document bytes) to the dashboard. Empty when
 *  the message carries no media or its bytes were never archived. */
public interface FetchConversationMediaUseCase {

  Optional<MediaContent> fetch(Command command);

  record Command(UserId requesterId, ConversationId conversationId, MessageId messageId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
      Objects.requireNonNull(messageId, "messageId");
    }
  }

  record MediaContent(byte[] bytes, String mimeType, String filename) {}
}
