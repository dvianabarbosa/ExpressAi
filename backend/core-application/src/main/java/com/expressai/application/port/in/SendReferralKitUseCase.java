package com.expressai.application.port.in;

import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Sends a referrer their "referral kit" over WhatsApp: their personal share link plus an
 * explanation of how the programme works. Triggered by the owner from the admin panel once a
 * conversation has a referral code assigned.
 *
 * <p>Free-form text requires the contact to be inside WhatsApp's 24h customer-service window;
 * outside it the send is refused ({@link Result#OUTSIDE_WINDOW}) and the owner can fall back to
 * copying the link manually.
 */
public interface SendReferralKitUseCase {

  Result send(Command command);

  enum Result {
    SENT,
    CAMPAIGN_DISABLED,
    NO_CODE,
    NO_WHATSAPP_NUMBER,
    OUTSIDE_WINDOW
  }

  record Command(UserId requesterId, ConversationId conversationId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(conversationId, "conversationId");
    }
  }
}
