package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.out.OwnerSpendNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import com.expressai.application.port.out.SpendBudgetRepository;
import com.expressai.application.port.out.SpendBudgetRepository.AccountMonth;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.domain.entity.Subscription;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.Plan;
import com.expressai.domain.enums.SubscriptionStatus;
import com.expressai.domain.id.UserId;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SpendBudgetServiceTest {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  /** What an operator on a billing instance would set: the same $2 on every plan. */
  private static final Map<String, Long> CAPS = Map.of(
      "FREE", 2_000_000L, "BASIC", 2_000_000L, "PRO", 2_000_000L, "BUSINESS", 2_000_000L);

  private Instant now = Instant.parse("2026-10-06T10:00:00Z");
  private final Map<String, AccountMonth> byBot = new HashMap<>();
  private final AtomicInteger reads = new AtomicInteger();
  private boolean failReads;
  private Instant lastMonthStart;
  private final Set<String> claimed = new HashSet<>();
  private final List<String> sent = new ArrayList<>();

  private final SpendBudgetRepository repository = new SpendBudgetRepository() {
    @Override
    public Optional<AccountMonth> forBot(String botId, Instant monthStart) {
      reads.incrementAndGet();
      lastMonthStart = monthStart;
      if (failReads) {
        throw new IllegalStateException("db down");
      }
      return Optional.ofNullable(byBot.get(botId));
    }

    @Override
    public Optional<AccountMonth> forUser(String userId, Instant monthStart) {
      return byBot.values().stream().filter(a -> a.userId().equals(userId)).findFirst();
    }

    @Override
    public List<AccountMonth> owners(Instant monthStart) {
      return List.copyOf(byBot.values());
    }
  };
  private final SpendAlertRepository alerts = (userId, kind, period, at) ->
      claimed.add(userId + "|" + kind + "|" + period);
  private final OwnerSpendNotifier notifier = (to, subject, body) ->
      sent.add(to + "|" + subject + "|" + body);

  /** The operator set {@link #CAPS}; billing is configured. */
  private SpendBudgetService service() {
    return service(CAPS, true);
  }

  private SpendBudgetService service(Map<String, Long> operatorCaps, boolean billing) {
    return new SpendBudgetService(repository, alerts, notifier, () -> now, MADRID, operatorCaps,
        billing, 0.15, "https://app.test/billing");
  }

  private static AccountMonth account(String userId, String plan, Long override, long metered,
      long voiceSeconds) {
    return new AccountMonth(userId, userId + "@x.test", plan, override, "es", metered,
        voiceSeconds);
  }

  @Test
  void voiceNeedsAPaidPlanUnlessSponsored() {
    byBot.put("free", account("u1", "FREE", null, 0, 0));
    byBot.put("free-sponsored", account("u2", "FREE", -1L, 0, 0));
    byBot.put("pro", account("u4", "PRO", null, 0, 0));
    byBot.put("pro-sponsored", account("u7", "PRO", -1L, 0, 0));
    SpendBudgetService service = service();

    assertThat(service.voicePlanAllowed("free")).isFalse();
    assertThat(service.voicePlanAllowed("free-sponsored")).isTrue();
    assertThat(service.voicePlanAllowed("pro")).isTrue();
    assertThat(service.voicePlanAllowed("pro-sponsored")).isTrue();
  }

  @Test
  void voicePlanAllowedRespectsEffectivePlan() {
    byBot.put("bot-free-user", account("u-free", "FREE", null, 0, 0));
    SpendBudgetService service = service();

    // No resolver set -> the stored plan decides (refused)
    assertThat(service.voicePlanAllowed("bot-free-user")).isFalse();

    // Effective plan BUSINESS (no subscription, unlimited default) -> allowed
    service.setPlanResolver(PlanResolver.of(subscriptions(null), Plan.BUSINESS));
    assertThat(service.voicePlanAllowed("bot-free-user")).isTrue();

    // Same account with effective plan FREE -> refused
    service.setPlanResolver(PlanResolver.of(subscriptions(null), Plan.FREE));
    assertThat(service.voicePlanAllowed("bot-free-user")).isFalse();
  }

  @Test
  void voicePlanCheckFailsOpenWhenThePlanCannotBeRead() {
    byBot.put("bot-free-user", account("u-free", "FREE", null, 0, 0));
    SpendBudgetService service = service();
    service.setPlanResolver(
        PlanResolver.of(subscriptions(new IllegalStateException("db down")), Plan.FREE));

    assertThat(service.voicePlanAllowed("bot-free-user")).isTrue();
  }

  /** A subscription store with no rows; with {@code failure} set, every read throws it. */
  private static SubscriptionRepository subscriptions(RuntimeException failure) {
    return subscriptions(Map.of(), failure);
  }

  /** A subscription store holding one row per user id in {@code plans}, as Stripe would leave it. */
  private static SubscriptionRepository subscribed(Map<String, Plan> plans) {
    return subscriptions(plans, null);
  }

  private static SubscriptionRepository subscriptions(Map<String, Plan> plans,
      RuntimeException failure) {
    Instant at = Instant.parse("2026-10-01T00:00:00Z");
    return new SubscriptionRepository() {
      @Override
      public Optional<Subscription> findByUserId(UserId userId) {
        if (failure != null) {
          throw failure;
        }
        Plan plan = plans.get(userId.value());
        return plan == null ? Optional.empty() : Optional.of(Subscription.rehydrate(userId, plan,
            SubscriptionStatus.ACTIVE, "cus_" + userId.value(), "sub_" + userId.value(), null,
            false, at, at));
      }

      @Override
      public Optional<Subscription> findByStripeCustomerId(String stripeCustomerId) {
        return Optional.empty();
      }

      @Override
      public Subscription save(Subscription s) {
        return s;
      }
    };
  }

  @Test
  void voiceFailsOpenForAnUnknownBotAndAnUnreadableLedger() {
    byBot.put("free", account("u1", "FREE", null, 0, 0));
    SpendBudgetService service = service();

    assertThat(service.voicePlanAllowed("unknown")).isTrue();

    failReads = true;
    assertThat(service.voicePlanAllowed("free")).isTrue();
  }

  @Test
  void usedFractionReportsTheShareOfTheCapAndZeroWhenUncappedOrUnreadable() {
    byBot.put("fresh", account("u1", "FREE", null, 0, 0));
    byBot.put("half", account("u2", "FREE", null, 1_000_000, 0));
    byBot.put("uncapped", account("u3", "FREE", -1L, 9_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.usedFraction("fresh")).isZero();
    assertThat(service.usedFraction("half")).isEqualTo(0.5);
    assertThat(service.usedFraction("uncapped")).isZero();
    assertThat(service.usedFraction("unknown")).isZero();

    failReads = true;
    byBot.put("broken", account("u4", "FREE", null, 2_000_000, 0));
    assertThat(service.usedFraction("broken")).isZero();
  }

  @Test
  void freePlanIsCappedAtItsAmount() {
    byBot.put("under", account("u1", "FREE", null, 1_999_999, 0));
    byBot.put("over", account("u2", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("under")).isFalse();
    assertThat(service.platformCapReached("over")).isTrue();
  }

  @Test
  void eachPlanUsesItsOwnSetting() {
    Map<String, Long> caps = Map.of(
        "FREE", 2_000_000L, "BASIC", 5_000_000L, "PRO", 15_000_000L, "BUSINESS", 40_000_000L);
    byBot.put("basic", account("u1", "BASIC", null, 4_999_999, 0));
    byBot.put("pro-used-basic-amount", account("u2", "PRO", null, 5_000_000, 0));
    byBot.put("pro-over", account("u3", "PRO", null, 15_000_000, 0));
    SpendBudgetService service = service(caps, true);

    assertThat(service.platformCapReached("basic")).isFalse();
    assertThat(service.platformCapReached("pro-used-basic-amount")).isFalse();
    assertThat(service.platformCapReached("pro-over")).isTrue();
  }

  @Test
  void aBillingInstanceWithNothingSetUsesTheHostedDefaultOfTheProPlan() {
    byBot.put("pro-under", account("u1", "PRO", null, 14_999_999, 0));
    byBot.put("pro-over", account("u2", "PRO", null, 15_000_000, 0));
    byBot.put("business-under", account("u3", "BUSINESS", null, 39_999_999, 0));
    SpendBudgetService service = service(Map.of(), true);

    assertThat(service.platformCapReached("pro-under")).isFalse();
    assertThat(service.platformCapReached("pro-over")).isTrue();
    assertThat(service.platformCapReached("business-under")).isFalse();
    assertThat(service.forUser("u1").capMicros()).isEqualTo(15_000_000L);
  }

  @Test
  void aPlanWithoutASettingGetsTheFreeAmountInsteadOfBeingUncapped() {
    byBot.put("future", account("u1", "ENTERPRISE", null, 2_000_000, 0));
    byBot.put("unset", account("u2", null, null, 2_000_000, 0));
    SpendBudgetService hosted = service(Map.of(), true);

    assertThat(hosted.platformCapReached("future")).isTrue();
    assertThat(hosted.platformCapReached("unset")).isTrue();

    // The operator's FREE amount is what such a plan gets, too.
    SpendBudgetService operator = service(Map.of("FREE", 3_000_000L), false);
    assertThat(operator.forUser("u1").capMicros()).isEqualTo(3_000_000L);
  }

  @Test
  void withoutBillingAndNoSettingsNobodyIsCapped() {
    byBot.put("business", account("u1", "BUSINESS", null, 50_000_000, 0));
    byBot.put("free", account("u2", "FREE", null, 50_000_000, 0));
    SpendBudgetService service = service(Map.of(), false);

    assertThat(service.platformCapReached("business")).isFalse();
    assertThat(service.platformCapReached("free")).isFalse();
    assertThat(service.usedFraction("business")).isZero();
    assertThat(service.forUser("u1").capped()).isFalse();
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).isEmpty();
  }

  @Test
  void withoutBillingAnOperatorCanStillCapAPlan() {
    byBot.put("business-over", account("u1", "BUSINESS", null, 20_000_000, 0));
    byBot.put("business-under", account("u2", "BUSINESS", null, 19_999_999, 0));
    byBot.put("pro", account("u3", "PRO", null, 90_000_000, 0));
    SpendBudgetService service = service(Map.of("BUSINESS", 20_000_000L), false);

    assertThat(service.platformCapReached("business-over")).isTrue();
    assertThat(service.platformCapReached("business-under")).isFalse();
    // A plan the operator left blank stays uncapped without billing.
    assertThat(service.platformCapReached("pro")).isFalse();
  }

  @Test
  void theStartupLineStatesTheEffectiveAllowances() {
    assertThat(service(Map.of(), false).describeAllowances())
        .isEqualTo("AI allowance: uncapped (no billing)");
    assertThat(service(Map.of(), true).describeAllowances())
        .isEqualTo("AI allowance per month: FREE $2.00, BASIC $5.00, PRO $15.00, BUSINESS $40.00");
    assertThat(service(Map.of("BUSINESS", 20_000_000L), false).describeAllowances())
        .isEqualTo("AI allowance per month: FREE uncapped, BASIC uncapped, PRO uncapped,"
            + " BUSINESS $20.00");
  }

  @Test
  void aSponsoredAccountStaysUncappedWhateverItsPlan() {
    byBot.put("sponsored", account("u1", "PRO", -1L, 900_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("sponsored")).isFalse();
    assertThat(service.usedFraction("sponsored")).isZero();
  }

  @Test
  void aProviderFollowsTheAccountAllowance() {
    byBot.put("under", account("u1", "FREE", null, 1_000_000, 0));
    byBot.put("over", account("u2", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.canSpend("under", AiProvider.OPENAI)).isTrue();
    assertThat(service.canSpend("over", AiProvider.ANTHROPIC)).isFalse();
    assertThat(service.canSpend(null, AiProvider.ANTHROPIC)).isTrue();
    assertThat(service.usedFraction("under")).isEqualTo(0.5);
  }

  @Test
  void theAccountOverrideWinsOverThePlanAndANegativeOneUncaps() {
    byBot.put("raised", account("u1", "FREE", 10_000_000L, 5_000_000, 0));
    byBot.put("capped-pro", account("u2", "PRO", 1_000_000L, 1_000_000, 0));
    byBot.put("uncapped", account("u3", "FREE", -1L, 50_000_000, 0));
    SpendBudgetService service = service(Map.of(), false);

    assertThat(service.platformCapReached("raised")).isFalse();
    assertThat(service.platformCapReached("capped-pro")).isTrue();
    assertThat(service.platformCapReached("uncapped")).isFalse();
  }

  @Test
  void aPositiveOverrideReplacesThePlanAmount() {
    byBot.put("ten", account("u1", "FREE", 10_000_000L, 9_999_999, 0));
    byBot.put("ten-over", account("u2", "FREE", 10_000_000L, 10_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("ten")).isFalse();
    assertThat(service.platformCapReached("ten-over")).isTrue();
  }

  @Test
  void voiceMinutesCountTowardsTheCap() {
    // $1.90 metered + 1 minute of voice at $0.15 = $2.05.
    byBot.put("caller", account("u1", "FREE", null, 1_900_000, 60));

    assertThat(service().platformCapReached("caller")).isTrue();
  }

  @Test
  void theMonthStartsOnTheSpendClock() {
    byBot.put("b", account("u1", "FREE", null, 0, 0));
    service().platformCapReached("b");

    // 1 Oct 00:00 in Madrid is 30 Sep 22:00 UTC.
    assertThat(lastMonthStart).isEqualTo(Instant.parse("2026-09-30T22:00:00Z"));
  }

  @Test
  void anAnswerIsReusedForAMinuteThenReRead() {
    byBot.put("b", account("u1", "FREE", null, 0, 0));
    SpendBudgetService service = service();

    service.platformCapReached("b");
    byBot.put("b", account("u1", "FREE", null, 3_000_000, 0));
    assertThat(service.platformCapReached("b")).isFalse();
    assertThat(reads).hasValue(1);

    now = now.plus(Duration.ofSeconds(61));
    assertThat(service.platformCapReached("b")).isTrue();
    assertThat(reads).hasValue(2);
  }

  @Test
  void aLedgerOutageFailsOpen() {
    failReads = true;

    assertThat(service().platformCapReached("b")).isFalse();
  }

  @Test
  void admitRefusesOnlyTheAttributedCappedBot() {
    byBot.put("over", account("u1", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service();

    service.admitCurrent(); // unattributed: never refused
    try (var s = SpendAttribution.forBot("over")) {
      assertThatThrownBy(service::admitCurrent).isInstanceOf(SpendCapReachedException.class);
    }
  }

  // users.plan is the Instagram Lab tier and stays FREE for a Stripe subscriber: the allowance
  // must follow the effective plan (the subscription, else the instance default) instead.

  @Test
  void aStripeSubscriberGetsTheAllowanceOfTheirSubscriptionNotOfTheStoredPlan() {
    byBot.put("basic", account("u-basic", "FREE", null, 4_000_000, 0));
    byBot.put("pro", account("u-pro", "FREE", null, 10_000_000, 0));
    byBot.put("free", account("u-free", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service(Map.of(), true);
    service.setPlanResolver(PlanResolver.of(
        subscribed(Map.of("u-basic", Plan.BASIC, "u-pro", Plan.PRO)), Plan.FREE,
        List.of("BASIC", "PRO"), true));

    assertThat(service.platformCapReached("basic")).isFalse();
    assertThat(service.forUser("u-basic").capMicros()).isEqualTo(5_000_000L);
    assertThat(service.platformCapReached("pro")).isFalse();
    assertThat(service.forUser("u-pro").capMicros()).isEqualTo(15_000_000L);
    // No subscription: the instance default (FREE) decides.
    assertThat(service.platformCapReached("free")).isTrue();
  }

  @Test
  void aSelfHostedOperatorCapAppliesToTheEffectivePlan() {
    // No billing: every account is BUSINESS by default, whatever users.plan says.
    byBot.put("over", account("u1", "FREE", null, 20_000_000, 0));
    byBot.put("under", account("u2", "FREE", null, 19_999_999, 0));
    SpendBudgetService businessCap = service(Map.of("BUSINESS", 20_000_000L), false);
    businessCap.setPlanResolver(PlanResolver.of(subscriptions(null), Plan.BUSINESS));

    assertThat(businessCap.platformCapReached("over")).isTrue();
    assertThat(businessCap.platformCapReached("under")).isFalse();

    // A FREE amount does not reach accounts whose effective plan is BUSINESS.
    SpendBudgetService freeCap = service(Map.of("FREE", 5_000_000L), false);
    freeCap.setPlanResolver(PlanResolver.of(subscriptions(null), Plan.BUSINESS));
    assertThat(freeCap.platformCapReached("over")).isFalse();
  }

  @Test
  void upgradingTheSubscriptionLiftsTheStopOnceTheCacheExpires() {
    byBot.put("b", account("u1", "FREE", null, 5_000_000, 0));
    Map<String, Plan> plans = new HashMap<>(Map.of("u1", Plan.BASIC));
    SpendBudgetService service = service(Map.of(), true);
    service.setPlanResolver(PlanResolver.of(subscribed(plans), Plan.FREE, List.of(), true));
    assertThat(service.platformCapReached("b")).isTrue();

    plans.put("u1", Plan.PRO);
    now = now.plus(Duration.ofSeconds(61));

    assertThat(service.platformCapReached("b")).isFalse();
  }

  @Test
  void anUnreadablePlanLeavesTheAccountUncappedRatherThanAtTheFreeAmount() {
    byBot.put("b", account("u1", "FREE", null, 10_000_000, 0));
    SpendBudgetService service = service(Map.of(), true);
    service.setPlanResolver(
        PlanResolver.of(subscriptions(new IllegalStateException("db down")), Plan.FREE));

    assertThat(service.platformCapReached("b")).isFalse();
  }

  @Test
  void voiceIgnoresTheStoredInstagramTierOnceThePlanResolverIsSet() {
    // users.plan PRO (an Instagram Lab grant) with no subscription on a billing instance.
    byBot.put("ig-pro", account("u1", "PRO", null, 0, 0));
    SpendBudgetService service = service();
    service.setPlanResolver(PlanResolver.of(subscriptions(null), Plan.FREE, List.of(), true));

    assertThat(service.voicePlanAllowed("ig-pro")).isFalse();
  }

  @Test
  void upgradingDuringTheMonthLiftsTheStopOnceTheCacheExpires() {
    byBot.put("b", account("u1", "BASIC", null, 5_000_000, 0));
    SpendBudgetService service = service(Map.of("BASIC", 5_000_000L, "PRO", 15_000_000L), true);
    assertThat(service.platformCapReached("b")).isTrue();

    byBot.put("b", account("u1", "PRO", null, 5_000_000, 0));
    now = now.plus(Duration.ofSeconds(61));

    assertThat(service.platformCapReached("b")).isFalse();
  }

  @Test
  void ownersAreWarnedAtEightyPercentOnceAMonth() {
    byBot.put("b", account("u1", "FREE", null, 1_600_000, 0));
    SpendBudgetService service = service();

    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).singleElement().asString()
        .startsWith("u1@x.test|").contains("80%");
  }

  @Test
  void reachingTheCapSendsTheReachedEmailOnlyOnce() {
    byBot.put("b", account("u1", "FREE", null, 1_600_000, 0));
    SpendBudgetService service = service();
    service.notifyOwners();

    byBot.put("b", account("u1", "FREE", null, 2_100_000, 0));
    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).hasSize(2);
    assertThat(sent.get(1)).contains("pausado");
  }

  @Test
  void jumpingStraightPastTheCapSkipsTheWarning() {
    byBot.put("b", account("u1", "FREE", null, 5_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(claimed).contains("u1|CAP_80|2026-10", "u1|CAP_100|2026-10");
    assertThat(sent).singleElement().asString().contains("pausado");
  }

  @Test
  void theAllowanceEmailsLinkToBillingAndAskToUpgradeWhenCheckoutIsOffered() {
    byBot.put("b", account("u1", "FREE", null, 2_100_000, 0));
    byBot.put("e", new AccountMonth("u2", "u2@x.test", "FREE", null, "en", 1_700_000, 0));
    SpendBudgetService service = service();
    service.setPlanResolver(
        PlanResolver.of(subscriptions(null), Plan.FREE, List.of("BASIC", "PRO"), true));

    assertThat(service.notifyOwners()).isEqualTo(2);

    assertThat(sent).hasSize(2).allSatisfy(mail -> assertThat(mail)
        .contains("https://app.test/billing")
        .doesNotContain("#ai-keys").doesNotContain("Anthropic key")
        .doesNotContain("clave de Anthropic").doesNotContain("AI key"));
    assertThat(sent).anySatisfy(mail -> assertThat(mail).startsWith("u1@x.test|")
        .contains("mejora tu plan"));
    assertThat(sent).anySatisfy(mail -> assertThat(mail).startsWith("u2@x.test|")
        .contains("85%").contains("upgrade your plan"));
    assertThat(claimed).noneMatch(claim -> claim.contains("GRACE_"));
  }

  @Test
  void withoutCheckoutTheEmailsSayWhenTheAllowanceResets() {
    byBot.put("e", new AccountMonth("u2", "u2@x.test", "FREE", null, "en", 2_100_000, 0));

    assertThat(service().notifyOwners()).isEqualTo(1);

    assertThat(sent).singleElement().asString()
        .contains("The allowance resets on 2026-11-01").contains("https://app.test/billing")
        .doesNotContain("upgrade");
  }

  @Test
  void uncappedAccountsAreNeverEmailed() {
    byBot.put("b", account("u1", "PRO", -1L, 90_000_000, 0));

    assertThat(service().notifyOwners()).isZero();
  }

  @Test
  void theBudgetReportsSpendCapAndReset() {
    byBot.put("b", account("u1", "FREE", null, 1_000_000, 0));

    SpendBudget budget = service().forUser("u1");

    assertThat(budget.capMicros()).isEqualTo(2_000_000L);
    assertThat(budget.percentUsed()).isEqualTo(50);
    assertThat(budget.resetsAt()).isEqualTo(Instant.parse("2026-10-31T23:00:00Z"));
  }
}
