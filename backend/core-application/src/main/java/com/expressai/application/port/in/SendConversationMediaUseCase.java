package com.expressai.application.port.in;

import com.expressai.domain.entity.Message;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Operator sends a media attachment (image or document) into a conversation from the dashboard.
 *  Like a manual text reply this pauses the bot — attaching a file is a human takeover. */
public interface SendConversationMediaUseCase {

  Message send(Command command);

  record Command(
      UserId requesterId,
      ConversationId conversationId,
      byte[] bytes,
      String mimeType,
      String filename,
      String caption,
      BotId expectedBot) {

    public Command(UserId requesterId, ConversationId conversationId, byte[] bytes, String mimeType,
        String filename, String caption) {
      this(requesterId, conversationId, bytes, mimeType, filename, caption, null);
    }

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
      Objects.requireNonNull(bytes, "bytes");
      if (bytes.length == 0) {
        throw new IllegalArgumentException("bytes must not be empty");
      }
      if (mimeType == null || mimeType.isBlank()) {
        throw new IllegalArgumentException("mimeType must not be blank");
      }
      filename = filename == null ? "" : filename.trim();
      caption = caption == null ? "" : caption.trim();
    }
  }
}
