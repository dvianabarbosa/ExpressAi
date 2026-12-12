package com.expressai.application.spend;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SpendReportRepository;
import com.expressai.application.port.out.SpendReportRepository.AccountInfo;
import com.expressai.application.port.out.SpendReportRepository.FeatureSpend;
import com.expressai.application.port.out.SpendReportRepository.VoiceSeconds;
import com.expressai.application.port.out.SpendReportRepository.Windows;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Merges the metered ledger with voice minutes (priced here, at report time) into one row per
 *  account. Day and month boundaries follow {@code zone}; 7 and 30 days are rolling. */
public final class SpendReportService implements GetSpendReportUseCase {

  private final SpendReportRepository repository;
  private final Clock clock;
  private final ZoneId zone;
  private final double voiceUsdPerMinute;

  public SpendReportService(SpendReportRepository repository, Clock clock, ZoneId zone,
      double voiceUsdPerMinute) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.zone = Objects.requireNonNull(zone, "zone");
    this.voiceUsdPerMinute = voiceUsdPerMinute;
  }

  Windows windowsAt(Instant now) {
    ZonedDateTime local = now.atZone(zone);
    ZonedDateTime today = local.toLocalDate().atStartOfDay(zone);
    return new Windows(today.toInstant(), now.minus(Duration.ofDays(7)),
        now.minus(Duration.ofDays(30)), today.withDayOfMonth(1).toInstant());
  }

  @Override
  public SpendReport report() {
    Instant now = clock.now();
    Windows windows = windowsAt(now);

    Map<String, Amounts> totals = new HashMap<>();
    Map<String, Amounts> estimated = new HashMap<>();
    Map<String, Amounts> ownerPaid = new HashMap<>();
    Amounts ownerPaidTotal = Amounts.ZERO;
    Amounts platformEstimated = Amounts.ZERO;
    Map<String, Map<String, Long>> byFeature = new HashMap<>();
    Amounts unattributed = Amounts.ZERO;
    for (FeatureSpend row : repository.featureSpend(windows)) {
      Amounts amounts = new Amounts(row.today(), row.last7(), row.last30(), row.monthToDate());
      if (row.ownerPaid()) {
        // The owner's own key paid for it: shown apart, in none of the platform figures.
        ownerPaidTotal = ownerPaidTotal.plus(amounts);
        if (row.userId() != null) {
          ownerPaid.merge(row.userId(), amounts, Amounts::plus);
        }
        continue;
      }
      if (row.userId() == null) {
        unattributed = unattributed.plus(amounts);
        continue;
      }
      totals.merge(row.userId(), amounts, Amounts::plus);
      if (row.estimated()) {
        estimated.merge(row.userId(), amounts, Amounts::plus);
        platformEstimated = platformEstimated.plus(amounts);
      }
      byFeature.computeIfAbsent(row.userId(), k -> new LinkedHashMap<>())
          .merge(row.feature(), row.last30(), Long::sum);
    }

    Map<String, Long> voiceSeconds30d = new HashMap<>();
    for (VoiceSeconds row : repository.voiceSeconds(windows)) {
      Amounts amounts = new Amounts(voiceMicros(row.today()), voiceMicros(row.last7()),
          voiceMicros(row.last30()), voiceMicros(row.monthToDate()));
      if (row.ownerPaid()) {
        ownerPaidTotal = ownerPaidTotal.plus(amounts);
        ownerPaid.merge(row.userId(), amounts, Amounts::plus);
        continue;
      }
      totals.merge(row.userId(), amounts, Amounts::plus);
      byFeature.computeIfAbsent(row.userId(), k -> new LinkedHashMap<>())
          .merge(SpendFeature.VOICE_CALL.name(), amounts.last30(), Long::sum);
      voiceSeconds30d.merge(row.userId(), row.last30(), Long::sum);
    }

    // Every bot owner is listed, at zero until its first metered call — the operator looks an
    // account up here by name, and "not on the page" must not be confused with "costs nothing".
    Map<String, AccountInfo> info = new HashMap<>();
    for (AccountInfo account : repository.accounts(totals.keySet())) {
      info.put(account.userId(), account);
    }
    Set<String> userIds = new HashSet<>(info.keySet());
    userIds.addAll(totals.keySet());
    userIds.addAll(ownerPaid.keySet());

    List<AccountSpend> accounts = new ArrayList<>();
    Amounts platform = unattributed;
    for (String userId : userIds) {
      AccountInfo account = info.get(userId);
      Amounts total = totals.getOrDefault(userId, Amounts.ZERO);
      platform = platform.plus(total);
      accounts.add(new AccountSpend(userId,
          account == null ? null : account.email(),
          account == null ? null : account.plan(),
          account == null ? List.of() : account.botNames(),
          total,
          Map.copyOf(byFeature.getOrDefault(userId, Map.of())),
          voiceSeconds30d.getOrDefault(userId, 0L),
          estimated.getOrDefault(userId, Amounts.ZERO),
          ownerPaid.getOrDefault(userId, Amounts.ZERO)));
    }
    accounts.sort(Comparator.comparingLong((AccountSpend a) -> a.total().last30()).reversed()
        .thenComparing(AccountSpend::userId));
    return new SpendReport(now, platform, unattributed, List.copyOf(accounts),
        platformEstimated, ownerPaidTotal);
  }

  private long voiceMicros(long seconds) {
    return Math.round(seconds / 60d * voiceUsdPerMinute * 1_000_000d);
  }
}
