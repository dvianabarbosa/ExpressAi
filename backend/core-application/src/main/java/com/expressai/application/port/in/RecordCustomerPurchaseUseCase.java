package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Records that an order for a conversation (phone number) was delivered/purchased — the operator's
 *  "mark delivered" action. Increments the customer's purchase count (and stamps the first-order
 *  time on the first one), so the bot knows they are no longer a first-time buyer. */
public interface RecordCustomerPurchaseUseCase {

  Conversation record(Command command);

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
