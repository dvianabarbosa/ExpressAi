package com.expressai.application.port.in;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Operator action that removes a single conversation from the admin list and from announcement
 *  sends. One-directional by design: there is no operator "restore" — a hidden conversation
 *  reappears automatically the next time the contact messages us. */
public interface HideConversationUseCase {

  void hide(Command command);

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
