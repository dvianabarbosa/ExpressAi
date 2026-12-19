package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;

/** Answers "may this bot still spend AI money this month?" (specs 2026-10-06-spend-cap and
 *  ai-allowance). Implementations fail OPEN: a guard that cannot read the ledger must not
 *  silence a bot. */
public interface SpendGuard {

  /** True when the bot's account has used its monthly allowance on the instance's keys. */
  boolean platformCapReached(String botId);

  /** May the bot make a call on {@code provider}? True while the allowance is not used. */
  default boolean canSpend(String botId, AiProvider provider) {
    return !platformCapReached(botId);
  }

  /** How much of its monthly allowance the bot's account has used, 1.0 = all of it. 0 when
   *  uncapped or unknown. Proactive supervisor work stops at half, so channel replies come
   *  first. */
  default double usedFraction(String botId) {
    return 0;
  }

  /** May the bot's account take voice calls at all? True on a paid plan, or when the account is
   *  sponsored (spec ai-allowance: calls need a plan other than FREE, because LiveKit minutes and
   *  the voice model are priced per minute). */
  default boolean voicePlanAllowed(String botId) {
    return true;
  }

  /** Throws {@link SpendCapReachedException} when the thread's {@link SpendAttribution} bot has
   *  used its allowance. Unattributed calls are never refused — there is no account to charge
   *  them to. See {@link AiCredentialsService}. */
  default void admitCurrent() {
    SpendAttribution.currentBotId().filter(this::platformCapReached).ifPresent(botId -> {
      throw new SpendCapReachedException(botId);
    });
  }

  /** For tests and services built without a cap. */
  SpendGuard OPEN = botId -> false;
}
