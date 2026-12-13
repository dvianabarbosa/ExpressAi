package com.expressai.application.port.in;

import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PlanFeature;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;

/**
 * Read model for an account's billing state: the current plan, this calendar month's message usage
 * and bot count, and the plan's hard limits and unlocked features. Backs the dashboard billing page.
 */
public interface GetAccountBillingUseCase {

  Billing forUser(UserId userId);

  /** A limit of {@code -1} means unlimited. {@code period} is the ISO year-month ("YYYY-MM"). */
  record Billing(
      String plan,
      String period,
      int monthlyUsed,
      int monthlyLimit,
      int botCount,
      int maxBots,
      List<PlanFeature> features,
      Spend spend,
      List<String> checkoutPlans) {

    public Billing(String plan, String period, int monthlyUsed, int monthlyLimit, int botCount,
        int maxBots, List<PlanFeature> features) {
      this(plan, period, monthlyUsed, monthlyLimit, botCount, maxBots, features, null, List.of());
    }

    public Billing(String plan, String period, int monthlyUsed, int monthlyLimit, int botCount,
        int maxBots, List<PlanFeature> features, Spend spend) {
      this(plan, period, monthlyUsed, monthlyLimit, botCount, maxBots, features, spend, List.of());
    }
  }

  /** This month's AI spend against the account's cap (specs spend-cap and ai-provider-keys),
   *  micro-USD. {@code platformSpentMicros} is what the platform paid; {@code spentMicros} is the
   *  same number, kept as an alias for one release. {@code capMicros} is null for an uncapped
   *  account; {@code resetsAt} is when the month rolls over and a reached cap lifts.
   *  {@code ownKeys} are the providers with a working key of the owner's, {@code failingKeys}
   *  those whose key the provider refused. {@code graceUntil} is the end of the notice period of
   *  an account that was uncapped before own keys, or null. */
  record Spend(long spentMicros, Long capMicros, int percentUsed, boolean reached,
      Instant resetsAt, long platformSpentMicros, List<AiProvider> ownKeys,
      List<AiProvider> failingKeys, Instant graceUntil) {

    public Spend(long spentMicros, Long capMicros, int percentUsed, boolean reached,
        Instant resetsAt) {
      this(spentMicros, capMicros, percentUsed, reached, resetsAt, spentMicros, List.of(),
          List.of(), null);
    }
  }
}
