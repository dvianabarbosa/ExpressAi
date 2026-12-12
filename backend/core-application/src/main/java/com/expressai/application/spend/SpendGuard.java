package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;

/** Answers "may this bot still spend AI money this month?" (specs 2026-10-06-spend-cap and
 *  ai-provider-keys). Implementations fail OPEN: a guard that cannot read the ledger must not
 *  silence a bot. */
public interface SpendGuard {

  /** True when the bot's account has used its monthly allowance on PLATFORM keys. Spend on the
   *  owner's own keys never counts toward it. */
  boolean platformCapReached(String botId);

  /** May the bot make a call on {@code provider}? True when the owner has a working key for that
   *  provider, or the platform allowance is not used. False for a failing own key. */
  default boolean canSpend(String botId, AiProvider provider) {
    return !platformCapReached(botId);
  }

  /** How much of its monthly platform allowance the bot's account has used, 1.0 = all of it. 0
   *  when uncapped, unknown, or the account has a working Anthropic key. Proactive supervisor work
   *  stops at half, so channel replies come first. */
  default double usedFraction(String botId) {
    return 0;
  }

  /** May the bot's account take voice calls at all? True on a paid plan, or when the account is
   *  sponsored (spec ai-provider-keys: calls need a paid plan, because LiveKit minutes and the
   *  voice model are priced per minute). */
  default boolean voicePlanAllowed(String botId) {
    return true;
  }

  /** May a call run on the PLATFORM's OpenAI key? Only for sponsored accounts and paid accounts
   *  still inside their notice period; every other account needs its own OpenAI key. */
  default boolean platformVoiceAllowed(String botId) {
    return true;
  }

  /** Throws {@link SpendCapReachedException} when the thread's {@link SpendAttribution} bot has
   *  used the platform allowance. Unattributed calls are never refused — there is no account to
   *  charge them to. Callers that already hold an owner's key for the provider do not call this:
   *  see {@link AiCredentialsService}. */
  default void admitCurrent() {
    SpendAttribution.currentBotId().filter(this::platformCapReached).ifPresent(botId -> {
      throw new SpendCapReachedException(botId);
    });
  }

  /** For tests and services built without a cap. */
  SpendGuard OPEN = botId -> false;
}
