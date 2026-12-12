package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.in.GetSpendReportUseCase.AccountSpend;
import com.expressai.application.port.in.GetSpendReportUseCase.Amounts;
import com.expressai.application.port.in.GetSpendReportUseCase.SpendReport;
import com.expressai.application.port.out.SpendReportRepository;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpendReportServiceTest {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  // 00:30 in Madrid on the 1st — still 31 Aug in UTC, so the zone decides both boundaries.
  private static final Instant NOW = Instant.parse("2026-08-31T22:30:00Z");

  private static class FakeRepo implements SpendReportRepository {
    List<FeatureSpend> features = List.of();
    List<VoiceSeconds> voice = List.of();
    Windows seen;

    @Override
    public List<FeatureSpend> featureSpend(Windows windows) {
      seen = windows;
      return features;
    }

    @Override
    public List<VoiceSeconds> voiceSeconds(Windows windows) {
      return voice;
    }

    List<String> idleOwners = List.of();

    @Override
    public List<AccountInfo> accounts(Collection<String> spendingUserIds) {
      return java.util.stream.Stream.concat(spendingUserIds.stream(), idleOwners.stream())
          .distinct()
          .map(id -> new AccountInfo(id, id + "@x.test", "FREE", List.of("bot of " + id)))
          .toList();
    }
  }

  @Test
  void aBotOwnerWithNoSpendYetIsListedAtZeroAfterTheSpenders() {
    FakeRepo repo = new FakeRepo();
    repo.features = List.of(new SpendReportRepository.FeatureSpend("u1", "CHAT", 1, 1, 1, 1));
    repo.idleOwners = List.of("adamo");

    SpendReport report = new SpendReportService(repo, () -> NOW, MADRID, 0.15).report();

    assertThat(report.accounts()).extracting(AccountSpend::userId).containsExactly("u1", "adamo");
    AccountSpend adamo = report.accounts().get(1);
    assertThat(adamo.total()).isEqualTo(Amounts.ZERO);
    assertThat(adamo.email()).isEqualTo("adamo@x.test");
    assertThat(adamo.byFeature()).isEmpty();
  }

  @Test
  void estimatedRowsCountInTheTotalAndAreReportedSeparately() {
    FakeRepo repo = new FakeRepo();
    repo.features = List.of(
        new SpendReportRepository.FeatureSpend("u1", "CHAT", 0, 0, 100, 100, true),
        new SpendReportRepository.FeatureSpend("u1", "CHAT", 5, 5, 5, 5, false));

    SpendReport report = new SpendReportService(repo, () -> NOW, MADRID, 0.15).report();

    AccountSpend u1 = report.accounts().get(0);
    assertThat(u1.total().last30()).isEqualTo(105);
    assertThat(u1.estimated().last30()).isEqualTo(100);
    assertThat(u1.measured().last30()).isEqualTo(5);
    assertThat(u1.byFeature()).containsEntry("CHAT", 105L);
    assertThat(report.estimated().last30()).isEqualTo(100);
  }

  @Test
  void ownerPaidSpendIsReportedApartAndCountsInNoPlatformFigure() {
    FakeRepo repo = new FakeRepo();
    repo.features = List.of(
        new SpendReportRepository.FeatureSpend("u1", "CHAT", 1, 2, 3, 4),
        new SpendReportRepository.FeatureSpend("u1", "CHAT", 100, 100, 100, 100, false, true),
        new SpendReportRepository.FeatureSpend("u2", "CHAT", 50, 50, 50, 50, false, true),
        new SpendReportRepository.FeatureSpend(null, "CHAT", 9, 9, 9, 9, false, true));
    // 10 platform minutes ($1.50) and 20 owner minutes ($3.00)
    repo.voice = List.of(
        new SpendReportRepository.VoiceSeconds("u1", 0, 0, 600, 0, false),
        new SpendReportRepository.VoiceSeconds("u1", 0, 0, 1_200, 0, true));

    SpendReport report = new SpendReportService(repo, () -> NOW, MADRID, 0.15).report();

    AccountSpend u1 = report.accounts().stream()
        .filter(a -> a.userId().equals("u1")).findFirst().orElseThrow();
    assertThat(u1.total().last30()).isEqualTo(3 + 1_500_000);
    assertThat(u1.byFeature()).containsEntry("CHAT", 3L).containsEntry("VOICE_CALL", 1_500_000L);
    assertThat(u1.voiceSeconds30d()).isEqualTo(600);
    assertThat(u1.ownerPaid().last30()).isEqualTo(100 + 3_000_000);
    assertThat(u1.ownerPaid().today()).isEqualTo(100);
    // an account that only ever used its own key is still listed
    AccountSpend u2 = report.accounts().stream()
        .filter(a -> a.userId().equals("u2")).findFirst().orElseThrow();
    assertThat(u2.total()).isEqualTo(Amounts.ZERO);
    assertThat(u2.ownerPaid().last30()).isEqualTo(50);
    assertThat(report.platform().last30()).isEqualTo(3 + 1_500_000);
    assertThat(report.unattributed()).isEqualTo(Amounts.ZERO);
    assertThat(report.ownerPaid().last30()).isEqualTo(100 + 50 + 9 + 3_000_000);
    // the abuse alerts read measured(): owner spend must never trip them
    assertThat(u1.measured().last30()).isEqualTo(3 + 1_500_000);
  }

  @Test
  void windowsFollowTheOperatorZone() {
    FakeRepo repo = new FakeRepo();
    new SpendReportService(repo, () -> NOW, MADRID, 0.15).report();
    assertThat(repo.seen.todayStart()).isEqualTo(Instant.parse("2026-08-31T22:00:00Z"));
    assertThat(repo.seen.monthStart()).isEqualTo(Instant.parse("2026-08-31T22:00:00Z"));
    assertThat(repo.seen.last7Start()).isEqualTo(Instant.parse("2026-08-24T22:30:00Z"));
  }

  @Test
  void mergesFeaturesAndVoiceSortsByThirtyDaysAndSeparatesUnattributed() {
    FakeRepo repo = new FakeRepo();
    repo.features = List.of(
        new SpendReportRepository.FeatureSpend("u1", "CHAT", 1, 2, 3, 4),
        new SpendReportRepository.FeatureSpend("u1", "OWNER_AGENT", 10, 20, 30, 40),
        new SpendReportRepository.FeatureSpend("u2", "INSTAGRAM_LAB", 0, 0, 500, 0),
        new SpendReportRepository.FeatureSpend(null, "CHAT", 7, 7, 7, 7));
    // 10 minutes at $0.15/min = $1.50
    repo.voice = List.of(new SpendReportRepository.VoiceSeconds("u1", 0, 0, 600, 0));

    SpendReport report = new SpendReportService(repo, () -> NOW, MADRID, 0.15).report();

    assertThat(report.accounts()).extracting(AccountSpend::userId).containsExactly("u1", "u2");
    AccountSpend u1 = report.accounts().get(0);
    assertThat(u1.total()).isEqualTo(new Amounts(11, 22, 1_500_033, 44));
    assertThat(u1.byFeature()).containsEntry("CHAT", 3L).containsEntry("OWNER_AGENT", 30L)
        .containsEntry("VOICE_CALL", 1_500_000L);
    assertThat(u1.voiceSeconds30d()).isEqualTo(600);
    assertThat(u1.email()).isEqualTo("u1@x.test");
    assertThat(report.unattributed()).isEqualTo(new Amounts(7, 7, 7, 7));
    assertThat(report.platform().last30()).isEqualTo(1_500_033 + 500 + 7);
  }
}
