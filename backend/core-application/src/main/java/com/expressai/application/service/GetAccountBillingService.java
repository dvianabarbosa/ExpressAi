package com.expressai.application.service;

import com.expressai.application.port.in.GetAccountBillingUseCase;
import com.expressai.application.port.in.GetAccountBillingUseCase.Spend;
import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.AccountAiKeyRepository.KeyInfo;
import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.spend.SpendBudget;
import com.expressai.application.spend.SpendBudgetService;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.PlanFeature;
import com.expressai.domain.id.UserId;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class GetAccountBillingService implements GetAccountBillingUseCase {

  private final SubscriptionRepository subscriptions;
  private final AccountUsageRepository accountUsage;
  private final BotRepository bots;
  private final Clock clock;
  private final ZoneId zone;
  private SpendBudgetService budgets;
  private AccountAiKeyRepository aiKeys;

  public GetAccountBillingService(
      SubscriptionRepository subscriptions,
      AccountUsageRepository accountUsage,
      BotRepository bots,
      Clock clock,
      ZoneId zone) {
    this.subscriptions = Objects.requireNonNull(subscriptions, "subscriptions");
    this.accountUsage = Objects.requireNonNull(accountUsage, "accountUsage");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.zone = Objects.requireNonNull(zone, "zone");
  }

  /** Setter-injected so hand-built tests keep working without the spend ledger. */
  @Autowired(required = false)
  public void setSpendBudgets(SpendBudgetService budgets) {
    this.budgets = budgets;
  }

  /** Setter-injected like the budgets; without it the spend block lists no keys. */
  @Autowired(required = false)
  public void setAiKeys(AccountAiKeyRepository aiKeys) {
    this.aiKeys = aiKeys;
  }

  @Override
  public Billing forUser(UserId userId) {
    Plan plan = subscriptions.findByUserId(userId).map(Subscription::plan).orElse(Plan.FREE);
    String period = YearMonth.from(clock.now().atZone(zone)).toString();
    int used = accountUsage.currentUsage(userId, period);
    int botCount = bots.findByOwner(userId).size();
    List<PlanFeature> features = Arrays.stream(PlanFeature.values()).filter(plan::allows).toList();
    return new Billing(
        plan.name(), period, used, plan.monthlyMessageLimit(), botCount, plan.maxBots(), features,
        spend(userId));
  }

  private static List<AiProvider> providers(List<KeyInfo> keys, AiKeyStatus status) {
    return keys.stream().filter(k -> k.status() == status).map(KeyInfo::provider).toList();
  }

  /** Null when the spend cap is not wired (hand-built tests) or the ledger read fails: the
   *  billing page must still load. */
  private Spend spend(UserId userId) {
    if (budgets == null) {
      return null;
    }
    try {
      SpendBudget b = budgets.forUser(userId.value());
      List<KeyInfo> keys = aiKeys == null ? List.of() : aiKeys.list(userId.value());
      return new Spend(b.spentMicros(), b.capMicros(), b.percentUsed(), b.reached(),
          b.resetsAt(), b.spentMicros(), providers(keys, AiKeyStatus.ACTIVE),
          providers(keys, AiKeyStatus.FAILING), b.graceUntil());
    } catch (RuntimeException ex) {
      System.getLogger(getClass().getName()).log(System.Logger.Level.WARNING,
          "[spend-cap] billing spend read failed for " + userId.value() + ": " + ex.getMessage());
      return null;
    }
  }
}
