package com.expressai.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Month-to-date spend per account for the monthly AI allowance (specs 2026-10-06-spend-cap and
 *  ai-allowance). Sums MEASURED ledger rows paid by the PLATFORM only (never the V117 estimates,
 *  never calls recorded as paid by the owner before keys were removed) plus raw voice seconds,
 *  which the service prices. */
public interface SpendBudgetRepository {

  /** {@code capOverrideMicros} is {@code users.spend_cap_micros}: null = plan default, negative =
   *  uncapped. {@code language} is the account's first bot's language. */
  record AccountMonth(String userId, String email, String plan, Long capOverrideMicros,
      String language, long meteredMicros, long voiceSeconds) {}

  /** The account that owns {@code botId}, empty for an unknown bot. */
  Optional<AccountMonth> forBot(String botId, Instant monthStart);

  /** The account with this id, empty when it does not exist. */
  Optional<AccountMonth> forUser(String userId, Instant monthStart);

  /** Every account that owns at least one bot. */
  List<AccountMonth> owners(Instant monthStart);
}
