package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;

/**
 * Closes the referral loop when a referee (Cliente B) finalises their first order — by ANY payment
 * method. Call this from every order-finalised path: the Stripe webhook for card payments, and the
 * cash/transfer confirmation path (operator action or the {@code confirm_order} LLM tool).
 *
 * <p>The operation is idempotent and safe to call for any conversation: if the conversation has no
 * pending referral it is a no-op. When it does, it (1) records the referee's discount as APPLIED,
 * (2) marks the {@code Referral} COMPLETED, (3) mints the referrer's (Cliente A) own reward
 * discount, and (4) notifies the referrer over WhatsApp (free text inside the 24h window, an
 * approved template outside it).
 */
public interface MarkReferralOrderCompletedUseCase {

  void onOrderCompleted(BotId botId, ConversationId refereeConversationId, Instant now);
}
