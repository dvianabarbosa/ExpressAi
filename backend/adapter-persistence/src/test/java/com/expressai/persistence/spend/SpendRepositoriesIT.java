package com.expressai.persistence.spend;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.SpendReportRepository.AccountInfo;
import com.expressai.application.port.out.SpendReportRepository.FeatureSpend;
import com.expressai.application.port.out.SpendReportRepository.VoiceSeconds;
import com.expressai.application.port.out.SpendReportRepository.Windows;
import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import com.expressai.domain.enums.PaidBy;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({JdbcUsageEventRepository.class, JdbcSpendReportRepository.class,
    JdbcSpendAlertRepository.class, JdbcSpendBudgetRepository.class})
class SpendRepositoriesIT extends AbstractPostgresIntegrationTest {

  private static final Instant NOW = Instant.parse("2026-09-25T10:00:00Z");
  private static final Windows WINDOWS = new Windows(
      Instant.parse("2026-09-24T22:00:00Z"), NOW.minusSeconds(7 * 86_400),
      NOW.minusSeconds(30 * 86_400), Instant.parse("2026-08-31T22:00:00Z"));

  @Autowired JdbcUsageEventRepository events;
  @Autowired JdbcSpendReportRepository report;
  @Autowired JdbcSpendAlertRepository alerts;
  @Autowired JdbcSpendBudgetRepository budgets;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void seed() {
    jdbc.update("INSERT INTO users (id, email, created_at, updated_at) "
        + "VALUES ('u1', 'owner@x.test', now(), now())");
    jdbc.update("INSERT INTO bots (id, user_id, name, personality, created_at, updated_at) "
        + "VALUES ('b1', 'u1', 'Shop bot', 'p', now(), now())");
  }

  private static UsageRecord chat() {
    return UsageRecord.tokens(SpendFeature.CHAT, "anthropic", "claude-sonnet-5", 100, 10, 0, 0,
        0);
  }

  @Test
  void appendResolvesTheAccountAndBucketsByWindow() {
    events.append(NOW.minusSeconds(3_600), "b1", chat(), 1_000);          // today
    events.append(NOW.minusSeconds(3 * 86_400), "b1", chat(), 200);       // 7d + mtd
    events.append(NOW.minusSeconds(26 * 86_400), "b1", chat(), 30);       // 30d, previous month
    events.append(NOW.minusSeconds(60 * 86_400), "b1", chat(), 99_999);   // outside every window
    events.append(NOW.minusSeconds(60), null, chat(), 5);                 // unattributed

    assertThat(jdbc.queryForObject(
        "SELECT user_id FROM usage_events WHERE bot_id = 'b1' LIMIT 1", String.class))
        .isEqualTo("u1");
    assertThat(report.featureSpend(WINDOWS)).containsExactlyInAnyOrder(
        new FeatureSpend("u1", "CHAT", 1_000, 1_200, 1_230, 1_200),
        new FeatureSpend(null, "CHAT", 5, 5, 5, 5));
  }

  @Test
  void estimatedRowsAreGroupedApart() {
    events.append(NOW.minusSeconds(60), "b1", chat(), 10);
    jdbc.update("INSERT INTO usage_events (occurred_at, bot_id, user_id, feature, provider, "
        + "model, cost_micros, estimated) VALUES (?, 'b1', 'u1', 'CHAT', 'anthropic', "
        + "'claude-sonnet-5', 7700, TRUE)", java.sql.Timestamp.from(NOW.minusSeconds(120)));

    assertThat(report.featureSpend(WINDOWS)).containsExactlyInAnyOrder(
        new FeatureSpend("u1", "CHAT", 10, 10, 10, 10, false),
        new FeatureSpend("u1", "CHAT", 7700, 7700, 7700, 7700, true));
  }

  @Test
  void ownerPaidRowsAreGroupedApartInTheReport() {
    events.append(NOW.minusSeconds(60), "b1", chat(), 10);
    events.append(NOW.minusSeconds(50), "b1", chat().paidBy(PaidBy.OWNER), 700);
    jdbc.update("INSERT INTO conversations (id, bot_id, whatsapp_jid, created_at, updated_at) "
        + "VALUES ('c1', 'b1', '34600000000@s.whatsapp.net', now(), now())");
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds) "
        + "VALUES ('v1', 'SCL_1', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 90)",
        java.sql.Timestamp.from(NOW.minusSeconds(600)));
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds, paid_by) "
        + "VALUES ('v2', 'SCL_2', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 600, 'OWNER')",
        java.sql.Timestamp.from(NOW.minusSeconds(500)));

    assertThat(report.featureSpend(WINDOWS)).containsExactlyInAnyOrder(
        new FeatureSpend("u1", "CHAT", 10, 10, 10, 10, false, false),
        new FeatureSpend("u1", "CHAT", 700, 700, 700, 700, false, true));
    assertThat(report.voiceSeconds(WINDOWS)).containsExactlyInAnyOrder(
        new VoiceSeconds("u1", 90, 90, 90, 90, false),
        new VoiceSeconds("u1", 600, 600, 600, 600, true));
  }

  /** Spec 2026-10-06-spend-cap: the month's MEASURED cost (estimates excluded, earlier months
   *  excluded), raw voice seconds, the per-account override and the first bot's language. */
  @Test
  void budgetSumsTheMonthsMeasuredSpendAndVoiceForTheBotsAccount() {
    Instant month = WINDOWS.monthStart();
    events.append(NOW.minusSeconds(60), "b1", chat(), 1_500);
    events.append(month.minusSeconds(60), "b1", chat(), 99_999);            // last month
    jdbc.update("INSERT INTO usage_events (occurred_at, bot_id, user_id, feature, provider, "
        + "model, cost_micros, estimated) VALUES (?, 'b1', 'u1', 'CHAT', 'anthropic', "
        + "'claude-sonnet-5', 7700, TRUE)", java.sql.Timestamp.from(NOW.minusSeconds(120)));
    jdbc.update("INSERT INTO conversations (id, bot_id, whatsapp_jid, created_at, updated_at) "
        + "VALUES ('c1', 'b1', '34600000000@s.whatsapp.net', now(), now())");
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds) "
        + "VALUES ('v1', 'SCL_1', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 90)",
        java.sql.Timestamp.from(NOW.minusSeconds(600)));
    jdbc.update("UPDATE users SET spend_cap_micros = 5000000 WHERE id = 'u1'");

    var account = budgets.forBot("b1", month).orElseThrow();

    assertThat(account.userId()).isEqualTo("u1");
    assertThat(account.plan()).isEqualTo("FREE");
    assertThat(account.capOverrideMicros()).isEqualTo(5_000_000L);
    assertThat(account.language()).isEqualTo("es");
    assertThat(account.meteredMicros()).isEqualTo(1_500);
    assertThat(account.voiceSeconds()).isEqualTo(90);
    assertThat(budgets.forUser("u1", month)).contains(account);
    assertThat(budgets.forBot("nope", month)).isEmpty();
    assertThat(budgets.owners(month)).contains(account);
  }

  @Test
  void budgetCountsOnlyWhatThePlatformPaidAndReadsTheGraceDate() {
    Instant month = WINDOWS.monthStart();
    events.append(NOW.minusSeconds(60), "b1", chat(), 1_500);
    events.append(NOW.minusSeconds(50), "b1", chat().paidBy(PaidBy.OWNER), 30_000_000);
    Instant grace = NOW.plusSeconds(86_400).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    jdbc.update("UPDATE users SET platform_ai_grace_until = ? WHERE id = 'u1'",
        java.sql.Timestamp.from(grace));

    var account = budgets.forBot("b1", month).orElseThrow();

    assertThat(account.meteredMicros()).isEqualTo(1_500);
    assertThat(account.graceUntil()).isEqualTo(grace);
    jdbc.update("UPDATE users SET platform_ai_grace_until = NULL WHERE id = 'u1'");
    assertThat(budgets.forUser("u1", month).orElseThrow().graceUntil()).isNull();
  }

  @Test
  void budgetCountsOnlyTheVoiceMinutesThePlatformPaidFor() {
    jdbc.update("INSERT INTO conversations (id, bot_id, whatsapp_jid, created_at, updated_at) "
        + "VALUES ('c1', 'b1', '34600000000@s.whatsapp.net', now(), now())");
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds) "
        + "VALUES ('v1', 'SCL_1', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 90)",
        java.sql.Timestamp.from(NOW.minusSeconds(600)));
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds, paid_by) "
        + "VALUES ('v2', 'SCL_2', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 600, 'OWNER')",
        java.sql.Timestamp.from(NOW.minusSeconds(500)));

    assertThat(budgets.forBot("b1", WINDOWS.monthStart()).orElseThrow().voiceSeconds())
        .isEqualTo(90);
  }

  @Test
  void theLedgerStoresWhoPaidAndDefaultsToThePlatform() {
    events.append(NOW, "b1", chat(), 1);
    events.append(NOW, "b1", chat().paidBy(PaidBy.OWNER), 2);

    assertThat(jdbc.queryForList(
        "SELECT paid_by FROM usage_events ORDER BY cost_micros", String.class))
        .containsExactly("PLATFORM", "OWNER");
  }

  @Test
  void budgetOverrideIsNullUntilSet() {
    assertThat(budgets.forUser("u1", WINDOWS.monthStart()).orElseThrow().capOverrideMicros())
        .isNull();
  }

  @Test
  void unknownBotIsStillRecorded() {
    events.append(NOW, "deleted-bot", chat(), 7);
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM usage_events WHERE bot_id = 'deleted-bot' AND user_id IS NULL",
        Integer.class)).isEqualTo(1);
  }

  @Test
  void voiceSecondsAndAccountsResolve() {
    jdbc.update("INSERT INTO conversations (id, bot_id, whatsapp_jid, created_at, updated_at) "
        + "VALUES ('c1', 'b1', '34600000000@s.whatsapp.net', now(), now())");
    jdbc.update("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, "
        + "direction, outcome, started_at, duration_seconds) "
        + "VALUES ('v1', 'SCL_1', 'b1', 'c1', 'INBOUND', 'COMPLETED', ?, 120)",
        java.sql.Timestamp.from(NOW.minusSeconds(600)));

    assertThat(report.voiceSeconds(WINDOWS))
        .contains(new VoiceSeconds("u1", 120, 120, 120, 120));
    assertThat(report.accounts(List.of("u1")))
        .contains(new AccountInfo("u1", "owner@x.test", "FREE", List.of("Shop bot")));
  }

  @Test
  void accountsListsEveryBotOwnerEvenWithoutSpend() {
    jdbc.update("INSERT INTO users (id, email, created_at, updated_at) "
        + "VALUES ('u_nobot', 'nobot@x.test', now(), now())");

    var list = report.accounts(List.of());
    assertThat(list).contains(new AccountInfo("u1", "owner@x.test", "FREE", List.of("Shop bot")));
    assertThat(list.stream().map(AccountInfo::userId)).doesNotContain("u_nobot");
  }

  @Test
  void alertClaimIsOncePerPeriod() {
    assertThat(alerts.claim("u1", "DAILY", "2026-09-25", NOW)).isTrue();
    assertThat(alerts.claim("u1", "DAILY", "2026-09-25", NOW)).isFalse();
    assertThat(alerts.claim("u1", "DAILY", "2026-09-26", NOW)).isTrue();
  }
}
