package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Operator toggle for a contact's global marketing opt-out — used to honour an unsubscribe asked
 *  for verbally/off-channel, or to resubscribe a contact who opts back in. */
public interface UpdateConversationMarketingOptOutUseCase {

  Conversation update(Command command);

  record Command(UserId requesterId, ConversationId conversationId, boolean optOut) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
