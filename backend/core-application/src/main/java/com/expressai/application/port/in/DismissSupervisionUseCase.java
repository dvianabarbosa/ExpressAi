package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;

/** The owner dismissing what the supervisor left on one conversation. */
public interface DismissSupervisionUseCase {

  Conversation clearNote(UserId userId, ConversationId conversationId);

  Conversation clearFlag(UserId userId, ConversationId conversationId);
}
