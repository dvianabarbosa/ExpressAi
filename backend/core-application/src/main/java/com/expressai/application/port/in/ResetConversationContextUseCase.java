package com.expressai.application.port.in;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Operator action that makes the assistant forget one conversation: the transcript stops being
 *  replayed to the model from here on, while every bubble stays in the database and in the
 *  dashboard. Unlike marking an order delivered — which checkpoints the context as a side effect —
 *  this records no purchase and touches nothing else about the customer. */
public interface ResetConversationContextUseCase {

  void reset(Command command);

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
