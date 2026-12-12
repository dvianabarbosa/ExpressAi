package com.expressai.domain.exception;

import com.expressai.domain.id.ConversationId;

public final class ConversationNotFoundException extends RuntimeException {

  private final ConversationId conversationId;

  public ConversationNotFoundException(ConversationId conversationId) {
    super("Conversation not found: " + conversationId.value());
    this.conversationId = conversationId;
  }

  public ConversationId conversationId() {
    return conversationId;
  }
}
