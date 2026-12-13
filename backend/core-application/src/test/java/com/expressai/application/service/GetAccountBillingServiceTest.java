package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.in.GetAccountBillingUseCase.Billing;
import com.expressai.application.port.in.GetAccountBillingUseCase.Spend;
import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.AccountAiKeyRepository.KeyInfo;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.spend.OwnerAiKeys;
import com.expressai.application.spend.SpendBudgetService;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import java.util.Map;
import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.PlanFeature;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetAccountBillingServiceTest {

  /** 2026-04-26 12:00 in São Paulo (UTC-3) → period 2026-04. */
  private static final Instant NOW = Instant.parse("2026-04-26T15:00:00Z");
  private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
  private static final UserId USER = UserId.of("u-1");

  @Mock private SubscriptionRepository subscriptions;
  @Mock private AccountUsageRepository accountUsage;
  @Mock private BotRepository bots;
  @Mock private Clock clock;
  @Mock private AccountAiKeyRepository aiKeys;
  @Mock private SecretCipher cipher;

  @Test
  void reportsFreeTierUsageWhenNoSubscriptionRow() {
    when(clock.now()).thenReturn(NOW);
    when(subscriptions.findByUserId(USER)).thenReturn(Optional.empty());
    when(accountUsage.currentUsage(USER, "2026-04")).thenReturn(42);
    when(bots.findByOwner(USER))
        .thenReturn(List.of(Bot.create(BotId.of("b1"), USER, "Helper", "Friendly", NOW)));

    Billing billing =
        new GetAccountBillingService(PlanResolver.of(subscriptions, Plan.FREE), accountUsage, bots, clock, ZONE).forUser(USER);

    assertThat(billing.plan()).isEqualTo("FREE");
    assertThat(billing.period()).isEqualTo("2026-04");
    assertThat(billing.monthlyUsed()).isEqualTo(42);
    assertThat(billing.monthlyLimit()).isEqualTo(100);
    assertThat(billing.botCount()).isEqualTo(1);
    assertThat(billing.maxBots()).isEqualTo(1);
    assertThat(billing.features()).doesNotContain(PlanFeature.ORDERS_PAYMENTS);
  }

  @Test
  void reportsProTierLimitsAndFeatures() {
    when(clock.now()).thenReturn(NOW);
    when(subscriptions.findByUserId(USER))
        .thenReturn(
            Optional.of(
                Subscription.rehydrate(
                    USER, Plan.PRO, SubscriptionStatus.ACTIVE, null, null, null, false, NOW, NOW)));
    when(accountUsage.currentUsage(USER, "2026-04")).thenReturn(1200);
    when(bots.findByOwner(USER)).thenReturn(List.of());

    Billing billing =
        new GetAccountBillingService(PlanResolver.of(subscriptions, Plan.FREE), accountUsage, bots, clock, ZONE).forUser(USER);

    assertThat(billing.plan()).isEqualTo("PRO");
    assertThat(billing.monthlyUsed()).isEqualTo(1200);
    assertThat(billing.monthlyLimit()).isEqualTo(5_000);
    assertThat(billing.maxBots()).isEqualTo(3);
    assertThat(billing.features())
        .contains(PlanFeature.ORDERS_PAYMENTS, PlanFeature.REMINDERS, PlanFeature.SURVEYS);
  }

  @Test
  void spendReportsPlatformSpendTheWorkingAndFailingOwnKeysAndTheNotice() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(USER)).thenReturn(List.of());
    Instant graceUntil = NOW.plusSeconds(86_400);
    SpendBudgetRepository.AccountMonth month = new SpendBudgetRepository.AccountMonth(
        USER.value(), "o@x.test", "PRO", null, "es", 1_500_000, 0, graceUntil);
    SpendBudgetRepository budgetRows = new SpendBudgetRepository() {
      @Override public Optional<AccountMonth> forBot(String botId, Instant monthStart) {
        return Optional.empty();
      }
      @Override public Optional<AccountMonth> forUser(String userId, Instant monthStart) {
        return Optional.of(month);
      }
      @Override public List<AccountMonth> owners(Instant monthStart) {
        return List.of(month);
      }
    };
    SpendBudgetService budgets = new SpendBudgetService(budgetRows, (u, k, p, at) -> true,
        (to, subject, body) -> { }, () -> NOW, ZONE, Map.of("FREE", 2_000_000L),
        new OwnerAiKeys(aiKeys, cipher, () -> NOW), 0.15, "https://app.test");
    when(aiKeys.list(USER.value())).thenReturn(List.of(
        new KeyInfo(AiProvider.ANTHROPIC, AiKeyStatus.ACTIVE, "1234", null, NOW),
        new KeyInfo(AiProvider.OPENAI, AiKeyStatus.FAILING, "9876",
            AiKeyFailureReason.NO_CREDIT, NOW)));
    when(subscriptions.findByUserId(USER))
        .thenReturn(
            Optional.of(
                Subscription.rehydrate(
                    USER, Plan.PRO, SubscriptionStatus.ACTIVE, null, null, null, false, NOW, NOW)));
    GetAccountBillingService service =
        new GetAccountBillingService(PlanResolver.of(subscriptions, Plan.FREE), accountUsage, bots, clock, ZONE);
    service.setSpendBudgets(budgets);
    service.setAiKeys(aiKeys);

    Spend spend = service.forUser(USER).spend();

    assertThat(spend.platformSpentMicros()).isEqualTo(1_500_000);
    assertThat(spend.spentMicros()).isEqualTo(spend.platformSpentMicros());
    assertThat(spend.ownKeys()).containsExactly(AiProvider.ANTHROPIC);
    assertThat(spend.failingKeys()).containsExactly(AiProvider.OPENAI);
    assertThat(spend.graceUntil()).isEqualTo(graceUntil);
    assertThat(spend.capMicros()).isNull(); // uncapped during the notice
  }

  @Test
  void reportsBusinessTierAndEmptyCheckoutPlansWhenDefaultBusinessAndNoBilling() {
    when(clock.now()).thenReturn(NOW);
    when(subscriptions.findByUserId(USER)).thenReturn(Optional.empty());
    when(accountUsage.currentUsage(USER, "2026-04")).thenReturn(42);
    when(bots.findByOwner(USER)).thenReturn(List.of());

    PlanResolver plans = PlanResolver.of(subscriptions, Plan.BUSINESS, List.of());
    Billing billing = new GetAccountBillingService(plans, accountUsage, bots, clock, ZONE).forUser(USER);

    assertThat(billing.plan()).isEqualTo("BUSINESS");
    assertThat(billing.monthlyLimit()).isEqualTo(-1);
    assertThat(billing.maxBots()).isEqualTo(-1);
    assertThat(billing.features()).containsExactlyInAnyOrder(PlanFeature.values());
    assertThat(billing.checkoutPlans()).isEmpty();
  }

  @Test
  void reportsFreeTierAndConfiguredCheckoutPlansWhenBillingConfigured() {
    when(clock.now()).thenReturn(NOW);
    when(subscriptions.findByUserId(USER)).thenReturn(Optional.empty());
    when(accountUsage.currentUsage(USER, "2026-04")).thenReturn(0);
    when(bots.findByOwner(USER)).thenReturn(List.of());

    PlanResolver plans = PlanResolver.of(subscriptions, Plan.FREE, List.of("BASIC", "PRO"));
    Billing billing = new GetAccountBillingService(plans, accountUsage, bots, clock, ZONE).forUser(USER);

    assertThat(billing.plan()).isEqualTo("FREE");
    assertThat(billing.checkoutPlans()).containsExactly("BASIC", "PRO");
  }
}
