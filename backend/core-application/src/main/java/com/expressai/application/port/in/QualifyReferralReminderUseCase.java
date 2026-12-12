package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;

/**
 * Counts a referee's daily-reminder activation toward their referrer's "free Monday menu"
 * milestone, and grants the reward when the referrer reaches a multiple of the milestone size.
 *
 * <p>Call this whenever a customer activates the daily-menu reminder. It is a no-op unless the
 * customer was referred AND holds a Spanish (+34) number; non-Spanish referees keep their normal
 * first-order discount but do not count toward the milestone. Each referral counts at most once
 * (sticky), and the reward repeats every milestone-size activations. No purchase is required.
 */
public interface QualifyReferralReminderUseCase {

  void onReminderActivated(BotId botId, ConversationId refereeConversationId, Instant now);
}
