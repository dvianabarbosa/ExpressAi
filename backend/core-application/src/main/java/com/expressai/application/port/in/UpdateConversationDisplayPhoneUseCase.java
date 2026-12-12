package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Sets (or clears) the operator-editable display label shown for a conversation in the
 *  admin panel. The underlying WhatsApp JID is left untouched — this only affects rendering. */
public interface UpdateConversationDisplayPhoneUseCase {

  Conversation update(Command command);

  record Command(UserId requesterId, ConversationId conversationId, String displayPhone) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
