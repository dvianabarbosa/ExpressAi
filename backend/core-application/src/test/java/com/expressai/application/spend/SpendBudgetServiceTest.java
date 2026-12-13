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
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.Plan;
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
  private static final Map<String, Long> CAPS = Map.of(
      "FREE", 2_000_000L, "BASIC", 2_000_000L, "PRO", 2_000_000L, "BUSINESS", 2_000_000L);

  private Instant now = Instant.parse("2026-10-06T10:00:00Z");
  private final Map<String, AccountMonth> byBot = new HashMap<>();
  private final AtomicInteger reads = new AtomicInteger();
  private boolean failReads;
  private Instant lastMonthStart;
  private final Set<String> claimed = new HashSet<>();
  private final List<String> sent = new ArrayList<>();
  private final InMemoryAccountAiKeys keys = new InMemoryAccountAiKeys();
  private final OwnerAiKeys ownerKeys =
      new OwnerAiKeys(keys, InMemoryAccountAiKeys.CIPHER, () -> now);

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

  private SpendBudgetService service() {
    return new SpendBudgetService(repository, alerts, notifier, () -> now, MADRID, CAPS,
        ownerKeys, 0.15, "https://app.test/billing");
  }

  private static AccountMonth account(String userId, String plan, Long override, long metered,
      long voiceSeconds) {
    return account(userId, plan, override, metered, voiceSeconds, null);
  }

  private static AccountMonth account(String userId, String plan, Long override, long metered,
      long voiceSeconds, Instant graceUntil) {
    return new AccountMonth(userId, userId + "@x.test", plan, override, "es", metered,
        voiceSeconds, graceUntil);
  }

  /** The bot's account owns an own key for {@code provider}, ACTIVE unless marked failing. */
  private void ownKey(String botId, AiProvider provider, boolean failing) {
    String userId = byBot.get(botId).userId();
    keys.botOwners.put(botId, userId);
    keys.save(userId, provider, "sk-own-key-1234", now);
    if (failing) {
      keys.markFailing(userId, provider, AiKeyFailureReason.INVALID_KEY, now);
    }
  }

  @Test
  void voiceNeedsAPaidPlanAndTheOwnerOpenAiKeyUnlessSponsoredOrInTheNoticePeriod() {
    Instant inTenDays = now.plusSeconds(10 * 86_400);
    Instant tenDaysAgo = now.minusSeconds(10 * 86_400);
    byBot.put("free", account("u1", "FREE", null, 0, 0));
    byBot.put("free-sponsored", account("u2", "FREE", -1L, 0, 0));
    byBot.put("free-grace", account("u3", "FREE", null, 0, 0, inTenDays));
    byBot.put("pro", account("u4", "PRO", null, 0, 0));
    byBot.put("pro-grace", account("u5", "PRO", null, 0, 0, inTenDays));
    byBot.put("pro-grace-over", account("u6", "PRO", null, 0, 0, tenDaysAgo));
    byBot.put("pro-sponsored", account("u7", "PRO", -1L, 0, 0));
    SpendBudgetService service = service();

    // May this account take voice calls at all?
    assertThat(service.voicePlanAllowed("free")).isFalse();
    assertThat(service.voicePlanAllowed("free-grace")).isFalse();
    assertThat(service.voicePlanAllowed("free-sponsored")).isTrue();
    assertThat(service.voicePlanAllowed("pro")).isTrue();
    assertThat(service.voicePlanAllowed("pro-sponsored")).isTrue();

    // May a call run on the platform's key, without an own one?
    assertThat(service.platformVoiceAllowed("free")).isFalse();
    assertThat(service.platformVoiceAllowed("free-grace")).isFalse();
    assertThat(service.platformVoiceAllowed("free-sponsored")).isTrue();
    assertThat(service.platformVoiceAllowed("pro")).isFalse();
    assertThat(service.platformVoiceAllowed("pro-grace")).isTrue();
    assertThat(service.platformVoiceAllowed("pro-grace-over")).isFalse();
    assertThat(service.platformVoiceAllowed("pro-sponsored")).isTrue();
  }

  @Test
  void voicePlanAllowedRespectsEffectivePlan() {
    byBot.put("bot-free-user", account("u-free", "FREE", null, 0, 0));
    SpendBudgetService service = service();

    // No resolver set -> today's rule (refused)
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
    return new SubscriptionRepository() {
      @Override
      public Optional<Subscription> findByUserId(UserId userId) {
        if (failure != null) {
          throw failure;
        }
        return Optional.empty();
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
    assertThat(service.platformVoiceAllowed("unknown")).isTrue();

    failReads = true;
    assertThat(service.voicePlanAllowed("free")).isTrue();
    assertThat(service.platformVoiceAllowed("free")).isTrue();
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
  void freePlanIsCappedAtItsDefault() {
    byBot.put("under", account("u1", "FREE", null, 1_999_999, 0));
    byBot.put("over", account("u2", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("under")).isFalse();
    assertThat(service.platformCapReached("over")).isTrue();
  }

  @Test
  void everyPlanGetsTheSameAllowance() {
    byBot.put("basic", account("u1", "BASIC", null, 2_000_000, 0));
    byBot.put("pro", account("u2", "PRO", null, 2_000_000, 0));
    byBot.put("business", account("u3", "BUSINESS", null, 2_000_000, 0));
    byBot.put("pro-under", account("u4", "PRO", null, 1_999_999, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("basic")).isTrue();
    assertThat(service.platformCapReached("pro")).isTrue();
    assertThat(service.platformCapReached("business")).isTrue();
    assertThat(service.platformCapReached("pro-under")).isFalse();
  }

  @Test
  void aPlanNotListedUsesTheFreeValueInsteadOfBeingUncapped() {
    byBot.put("future", account("u1", "ENTERPRISE", null, 2_000_000, 0));
    byBot.put("unset", account("u2", null, null, 2_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("future")).isTrue();
    assertThat(service.platformCapReached("unset")).isTrue();
  }

  @Test
  void aProAccountInItsNoticePeriodKeepsTheOldUncappedRule() {
    Instant inTenDays = now.plus(Duration.ofDays(10));
    byBot.put("pro-grace", account("u1", "PRO", null, 500_000_000, 0, inTenDays));
    byBot.put("free-grace", account("u2", "FREE", null, 2_000_000, 0, inTenDays));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("pro-grace")).isFalse();
    // Only plans that had no cap before are spared; FREE was always capped.
    assertThat(service.platformCapReached("free-grace")).isTrue();
  }

  @Test
  void aProAccountIsCappedOnceItsNoticePeriodEnds() {
    byBot.put("pro", account("u1", "PRO", null, 2_000_000, 0, now.minusSeconds(1)));

    assertThat(service().platformCapReached("pro")).isTrue();
  }

  @Test
  void aSponsoredAccountStaysUncappedWhateverItsPlanOrGrace() {
    byBot.put("sponsored", account("u1", "PRO", -1L, 900_000_000, 0));
    byBot.put("sponsored-after-grace",
        account("u2", "PRO", -1L, 900_000_000, 0, now.minusSeconds(1)));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("sponsored")).isFalse();
    assertThat(service.platformCapReached("sponsored-after-grace")).isFalse();
    assertThat(service.usedFraction("sponsored")).isZero();
  }

  @Test
  void anOwnAnthropicKeyKeepsTheAssistantRunningOverTheAllowance() {
    byBot.put("b", account("u1", "FREE", null, 2_500_000, 0));
    ownKey("b", AiProvider.ANTHROPIC, false);
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("b")).isTrue();
    assertThat(service.canSpend("b", AiProvider.ANTHROPIC)).isTrue();
    // The other providers have no key of their own: the used allowance still stops them.
    assertThat(service.canSpend("b", AiProvider.OPENAI)).isFalse();
    assertThat(service.canSpend("b", AiProvider.GEMINI)).isFalse();
    // And an own Anthropic key lifts the supervisor's 50% rule.
    assertThat(service.usedFraction("b")).isZero();
  }

  @Test
  void theBudgetCarriesTheNoticeEndOnlyWhileTheNoticeRuns() {
    byBot.put("in", account("u1", "PRO", null, 0, 0, now.plusSeconds(3600)));
    byBot.put("over", account("u2", "PRO", null, 0, 0, now.minusSeconds(1)));
    byBot.put("none", account("u3", "PRO", null, 0, 0));
    SpendBudgetService service = service();

    assertThat(service.forUser("u1").graceUntil()).isEqualTo(now.plusSeconds(3600));
    assertThat(service.forUser("u1").capped()).isFalse();
    assertThat(service.forUser("u2").graceUntil()).isNull();
    assertThat(service.forUser("u3").graceUntil()).isNull();
  }

  @Test
  void aProviderWithoutAnOwnKeyFollowsThePlatformAllowance() {
    byBot.put("under", account("u1", "FREE", null, 1_000_000, 0));
    byBot.put("over", account("u2", "FREE", null, 2_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.canSpend("under", AiProvider.OPENAI)).isTrue();
    assertThat(service.canSpend("over", AiProvider.ANTHROPIC)).isFalse();
    assertThat(service.canSpend(null, AiProvider.ANTHROPIC)).isTrue();
    assertThat(service.usedFraction("under")).isEqualTo(0.5);
  }

  @Test
  void aFailingOwnKeyNeverFallsBackToThePlatformAllowance() {
    byBot.put("b", account("u1", "FREE", null, 0, 0));
    ownKey("b", AiProvider.ANTHROPIC, true);
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("b")).isFalse();
    assertThat(service.canSpend("b", AiProvider.ANTHROPIC)).isFalse();
    assertThat(service.canSpend("b", AiProvider.OPENAI)).isTrue();
    // A failing key does not lift the 50% rule.
    byBot.put("half", account("u2", "FREE", null, 1_000_000, 0));
    ownKey("half", AiProvider.ANTHROPIC, true);
    assertThat(service.usedFraction("half")).isEqualTo(0.5);
  }

  @Test
  void anUnreadableKeyStoreFailsOpenToThePlatformAllowance() {
    byBot.put("b", account("u1", "FREE", null, 1_000_000, 0));
    keys.botOwners.put("b", "u1");
    keys.failReads = true;
    SpendBudgetService service = service();

    assertThat(service.canSpend("b", AiProvider.ANTHROPIC)).isTrue();
    assertThat(service.usedFraction("b")).isEqualTo(0.5);
  }

  @Test
  void theAccountOverrideWinsOverThePlanAndANegativeOneUncaps() {
    byBot.put("raised", account("u1", "FREE", 10_000_000L, 5_000_000, 0));
    byBot.put("capped-pro", account("u2", "PRO", 1_000_000L, 1_000_000, 0));
    byBot.put("uncapped", account("u3", "FREE", -1L, 50_000_000, 0));
    SpendBudgetService service = service();

    assertThat(service.platformCapReached("raised")).isFalse();
    assertThat(service.platformCapReached("capped-pro")).isTrue();
    assertThat(service.platformCapReached("uncapped")).isFalse();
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
  void theAllowanceEmailsPointToTheAiKeysAndDropTheFindThePlanLine() {
    byBot.put("b", account("u1", "FREE", null, 2_100_000, 0));
    byBot.put("e", new AccountMonth("u2", "u2@x.test", "FREE", null, "en", 1_700_000, 0, null));

    assertThat(service().notifyOwners()).isEqualTo(2);

    assertThat(sent).hasSize(2).allSatisfy(mail -> assertThat(mail)
        .contains("https://app.test/billing")
        .doesNotContain("plan que te encaje").doesNotContain("right plan"));
    assertThat(sent).anySatisfy(mail -> assertThat(mail).startsWith("u1@x.test|")
        .contains("añade tu propia clave de Anthropic"));
    assertThat(sent).anySatisfy(mail -> assertThat(mail).startsWith("u2@x.test|")
        .contains("85%").contains("add your own Anthropic key"));
  }

  @Test
  void anAccountWithAnActiveAnthropicKeyGetsNoAllowanceEmail() {
    byBot.put("b", account("u1", "FREE", null, 5_000_000, 0));
    ownKey("b", AiProvider.ANTHROPIC, false);

    assertThat(service().notifyOwners()).isZero();
    assertThat(sent).isEmpty();
  }

  @Test
  void theNoticePeriodEmailsOnceAtTheStartAndOnceInTheLastWeek() {
    Instant until = now.plus(Duration.ofDays(20));
    byBot.put("b", account("u1", "PRO", null, 0, 0, until));
    SpendBudgetService service = service();

    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).singleElement().asString().contains("Añade tus claves de IA antes del");

    now = until.minus(Duration.ofDays(6));
    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).hasSize(2);
    assertThat(sent.get(1)).contains("Tu periodo de aviso de IA termina el");
    assertThat(claimed).contains("u1|GRACE_START|2026-10-26", "u1|GRACE_7D|2026-10-26");
  }

  @Test
  void noNoticeEmailForSponsoredAccountsOrAccountsWithAnAnthropicKey() {
    Instant until = now.plus(Duration.ofDays(20));
    byBot.put("sponsored", account("u1", "PRO", -1L, 0, 0, until));
    byBot.put("ready", account("u2", "PRO", null, 0, 0, until));
    ownKey("ready", AiProvider.ANTHROPIC, false);
    byBot.put("over", account("u3", "PRO", null, 0, 0, now.minusSeconds(1)));

    assertThat(service().notifyOwners()).isZero();
  }

  @Test
  void aFailingKeyEmailsTheOwnerOncePerFailure() {
    byBot.put("b", account("u1", "FREE", null, 0, 0));
    ownKey("b", AiProvider.ANTHROPIC, true);
    SpendBudgetService service = service();

    assertThat(service.notifyOwners()).isEqualTo(1);
    assertThat(service.notifyOwners()).isZero();
    assertThat(sent).singleElement().asString()
        .startsWith("u1@x.test|Tu clave de Anthropic ha dejado de funcionar")
        .contains("Nunca pasamos a la clave de la plataforma");

    // Replaced and failing again: a new failure, a new email.
    keys.noticeClaimed.clear();
    assertThat(service.notifyOwners()).isEqualTo(1);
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
