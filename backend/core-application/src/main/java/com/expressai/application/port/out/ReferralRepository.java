package com.expressai.application.port.out;

import com.expressai.domain.entity.Referral;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Optional;

public interface ReferralRepository {

  Referral save(Referral referral);

  /** How many referrals have been created for a bot since {@code since} — the daily circuit
   *  breaker that caps how many new referrals are accepted before falling back to the normal flow. */
  int countByBotIdCreatedSince(BotId botId, Instant since);

  /** Any referral where this conversation is the referee — used to reject a second referral for a
   *  customer who was already invited (idempotency on the deep-link interceptor). */
  Optional<Referral> findByRefereeConversationId(ConversationId refereeConversationId);

  /** The still-open referral for this referee, if any — looked up when their first order is
   *  finalised so the referrer's reward can be unlocked exactly once. */
  Optional<Referral> findPendingFirstOrderByRefereeConversationId(
      ConversationId refereeConversationId);

  /** How many of a referrer's referees have qualified toward the free-Monday-menu milestone
   *  (i.e. activated the daily reminder with a +34 number). Compared against the milestone size. */
  int countReminderQualifiedByReferrer(ConversationId referrerConversationId);
}
