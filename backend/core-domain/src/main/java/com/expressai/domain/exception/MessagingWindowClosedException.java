package com.expressai.domain.exception;

import com.expressai.domain.id.ConversationId;

/** Raised when a free-form message is requested for a WhatsApp conversation whose 24-hour
 *  customer-service window has closed (Meta rejects non-template sends outside it). Maps to 422
 *  with code {@code outside_messaging_window}; template sends are the v2 answer. */
public final class MessagingWindowClosedException extends RuntimeException {

  public MessagingWindowClosedException(ConversationId conversationId) {
    super("conversation " + conversationId
        + " is outside the 24h messaging window; free-form sends are rejected by WhatsApp");
  }
}
