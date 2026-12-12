package com.expressai.application.port.in;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Sets (or clears, when {@code referralCode} is null/blank) the owner-assigned referral code a
 *  customer shares with friends. The code is normalised to upper-case and must be unique per bot;
 *  a clash surfaces as a persistence constraint violation. */
public interface AssignReferralCodeUseCase {

  Conversation assign(Command command);

  record Command(UserId requesterId, ConversationId conversationId, String referralCode) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
