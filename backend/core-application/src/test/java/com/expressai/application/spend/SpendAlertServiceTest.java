package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.in.GetSpendReportUseCase.AccountSpend;
import com.expressai.application.port.in.GetSpendReportUseCase.Amounts;
import com.expressai.application.port.in.GetSpendReportUseCase.SpendReport;
import com.expressai.application.port.out.SpendAlertNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SpendAlertServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-25T10:00:00Z");
  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  private static final SpendAlertService.Settings SETTINGS =
      new SpendAlertService.Settings(true, 2_000_000, 15_000_000, true);

  private final Set<String> claimed = new HashSet<>();
  private final SpendAlertRepository alerts = (userId, kind, period, at) ->
      claimed.add(userId + "|" + kind + "|" + period);
  private final List<String> subjects = new ArrayList<>();
  private final SpendAlertNotifier notifier = (subject, body) -> subjects.add(subject);

  private static AccountSpend account(String id, Amounts total) {
    return new AccountSpend(id, id + "@x.test", "FREE", List.of("bot"), total,
        Map.of("CHAT", total.last30()), 0);
  }

  private static GetSpendReportUseCase reportOf(AccountSpend... accounts) {
    return () -> new SpendReport(NOW, Amounts.ZERO, Amounts.ZERO, List.of(accounts));
  }

  @Test
  void alertsOncePerAccountKindAndPeriod() {
    GetSpendReportUseCase reports = reportOf(
        account("heavy", new Amounts(2_500_000, 3_000_000, 16_000_000, 16_000_000)),
        account("light", new Amounts(100_000, 200_000, 300_000, 300_000)));
    SpendAlertService service = new SpendAlertService(reports, alerts, notifier, MADRID, SETTINGS);

    assertThat(service.checkThresholds()).isEqualTo(2);
    assertThat(service.checkThresholds()).isZero();
    assertThat(claimed).containsExactlyInAnyOrder("heavy|DAILY|2026-09-25",
        "heavy|MONTHLY|2026-09");
    assertThat(subjects).first().asString().contains("heavy@x.test").contains("$2.50");
  }

  @Test
  void backfilledEstimatesNeverTriggerAnAlert() {
    Amounts big = new Amounts(9_000_000, 9_000_000, 90_000_000, 90_000_000);
    AccountSpend estimatedOnly = new AccountSpend("old", "old@x.test", "FREE", List.of("bot"),
        big, Map.of("CHAT", big.last30()), 0, big);
    SpendAlertService service = new SpendAlertService(() -> new SpendReport(NOW, big,
        Amounts.ZERO, List.of(estimatedOnly), big), alerts, notifier, MADRID, SETTINGS);

    assertThat(service.checkThresholds()).isZero();
    assertThat(claimed).isEmpty();
  }

  @Test
  void failedSendKeepsTheClaim() {
    SpendAlertNotifier broken = (s, b) -> {
      throw new IllegalStateException("smtp down");
    };
    SpendAlertService service = new SpendAlertService(
        reportOf(account("heavy", new Amounts(2_500_000, 0, 0, 0))), alerts, broken, MADRID,
        SETTINGS);
    assertThat(service.checkThresholds()).isZero();
    assertThat(claimed).containsExactly("heavy|DAILY|2026-09-25");
  }

  @Test
  void disabledSendsNothing() {
    SpendAlertService service = new SpendAlertService(
        reportOf(account("heavy", new Amounts(9_000_000, 0, 0, 90_000_000))), alerts, notifier,
        MADRID, new SpendAlertService.Settings(false, 1, 1, true));
    assertThat(service.checkThresholds()).isZero();
    assertThat(service.sendDigest()).isFalse();
    assertThat(subjects).isEmpty();
  }

  @Test
  void withoutARecipientThresholdsAreRecordedButNothingIsSent() {
    SpendAlertService service = new SpendAlertService(
        reportOf(account("heavy", new Amounts(2_500_000, 0, 0, 0))), alerts, notifier, MADRID,
        new SpendAlertService.Settings(true, 2_000_000, 15_000_000, false));

    assertThat(service.checkThresholds()).isZero();
    assertThat(subjects).isEmpty();
    assertThat(claimed).containsExactly("heavy|DAILY|2026-09-25");
  }

  @Test
  void withoutARecipientTheDigestIsSkipped() {
    SpendAlertService service = new SpendAlertService(
        reportOf(account("a", new Amounts(0, 1_000_000, 1_000_000, 0))), alerts, notifier, MADRID,
        new SpendAlertService.Settings(true, 2_000_000, 15_000_000, false));

    assertThat(service.sendDigest()).isFalse();
    assertThat(subjects).isEmpty();
  }

  @Test
  void digestListsTopAccountsBySevenDays() {
    List<String> bodies = new ArrayList<>();
    SpendAlertService service = new SpendAlertService(
        reportOf(account("a", new Amounts(0, 1_000_000, 1_000_000, 0)),
            account("b", new Amounts(0, 4_000_000, 4_000_000, 0))),
        alerts, (s, b) -> bodies.add(b), MADRID, SETTINGS);
    assertThat(service.sendDigest()).isTrue();
    assertThat(bodies.get(0).indexOf("b@x.test")).isLessThan(bodies.get(0).indexOf("a@x.test"));
  }
}
