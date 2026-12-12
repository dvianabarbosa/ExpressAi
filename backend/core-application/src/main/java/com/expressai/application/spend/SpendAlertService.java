package com.expressai.application.spend;

import com.expressai.application.port.in.GetSpendReportUseCase;
import com.expressai.application.port.in.GetSpendReportUseCase.AccountSpend;
import com.expressai.application.port.in.GetSpendReportUseCase.Amounts;
import com.expressai.application.port.in.GetSpendReportUseCase.SpendReport;
import com.expressai.application.port.out.SpendAlertNotifier;
import com.expressai.application.port.out.SpendAlertRepository;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** The operator's spend alerts (spec 2026-09-25-account-spend-monitor §6): an hourly threshold
 *  check with a once-per-period claim taken BEFORE sending, and a daily digest. */
public final class SpendAlertService {

  private static final Logger log = System.getLogger(SpendAlertService.class.getName());
  static final int DIGEST_TOP = 10;

  /** Thresholds in micro-USD. {@code recipientConfigured} is false while no operator address is
   *  set: thresholds are still claimed (recorded) but no email goes out. */
  public record Settings(boolean enabled, long dailyMicros, long monthlyMicros,
      boolean recipientConfigured) {}

  private final GetSpendReportUseCase reports;
  private final SpendAlertRepository alerts;
  private final SpendAlertNotifier notifier;
  private final ZoneId zone;
  private final Settings settings;

  public SpendAlertService(GetSpendReportUseCase reports, SpendAlertRepository alerts,
      SpendAlertNotifier notifier, ZoneId zone, Settings settings) {
    this.reports = Objects.requireNonNull(reports, "reports");
    this.alerts = Objects.requireNonNull(alerts, "alerts");
    this.notifier = Objects.requireNonNull(notifier, "notifier");
    this.zone = Objects.requireNonNull(zone, "zone");
    this.settings = Objects.requireNonNull(settings, "settings");
  }

  /** Returns how many alerts were sent. */
  public int checkThresholds() {
    if (!settings.enabled()) {
      return 0;
    }
    SpendReport report = reports.report();
    ZonedDateTime local = report.generatedAt().atZone(zone);
    String day = local.format(DateTimeFormatter.ISO_LOCAL_DATE);
    String month = local.format(DateTimeFormatter.ofPattern("yyyy-MM"));
    int sent = 0;
    // Thresholds act on MEASURED spend only: a backfilled estimate must never page anyone.
    for (AccountSpend account : report.accounts()) {
      Amounts measured = account.measured();
      if (measured.today() >= settings.dailyMicros()
          && alert(account, "DAILY", day, report, "today", measured.today(),
              settings.dailyMicros())) {
        sent++;
      }
      if (measured.monthToDate() >= settings.monthlyMicros()
          && alert(account, "MONTHLY", month, report, "this month", measured.monthToDate(),
              settings.monthlyMicros())) {
        sent++;
      }
    }
    return sent;
  }

  private boolean alert(AccountSpend account, String kind, String period, SpendReport report,
      String window, long spent, long threshold) {
    if (!alerts.claim(account.userId(), kind, period, report.generatedAt())) {
      return false;
    }
    if (!settings.recipientConfigured()) {
      return false; // recorded above; nobody to tell
    }
    String subject = String.format(Locale.ROOT, "[ExpressAi spend] %s spent %s %s",
        label(account), usd(spent), window);
    String body = String.format(Locale.ROOT,
        "%s (%s plan, bots: %s) has spent %s %s, over the %s threshold.%n%n"
            + "Today %s · 7 days %s · 30 days %s · month to date %s%n%n30-day split:%n%s%n",
        label(account), account.plan(), String.join(", ", account.botNames()), usd(spent), window,
        usd(threshold), usd(account.total().today()), usd(account.total().last7()),
        usd(account.total().last30()), usd(account.total().monthToDate()),
        split(account.byFeature()));
    try {
      notifier.send(subject, body);
      return true;
    } catch (RuntimeException ex) {
      // The claim stays: a lost alert is quieter than a repeat every hour.
      log.log(Level.WARNING, "[spend] alert " + kind + " for " + account.userId()
          + " not sent: " + ex.getMessage());
      return false;
    }
  }

  /** Sends the daily digest; false when disabled, without a recipient, or the send failed. */
  public boolean sendDigest() {
    if (!settings.enabled() || !settings.recipientConfigured()) {
      return false;
    }
    SpendReport report = reports.report();
    StringBuilder body = new StringBuilder();
    body.append(String.format(Locale.ROOT,
        "Platform: today %s · 7 days %s · 30 days %s · month to date %s%n",
        usd(report.platform().today()), usd(report.platform().last7()),
        usd(report.platform().last30()), usd(report.platform().monthToDate())));
    if (report.unattributed().last30() > 0) {
      body.append(String.format(Locale.ROOT, "Unattributed (30 days): %s%n",
          usd(report.unattributed().last30())));
    }
    body.append(String.format(Locale.ROOT, "%nTop accounts by 7-day spend:%n"));
    report.accounts().stream()
        .sorted((a, b) -> Long.compare(b.total().last7(), a.total().last7()))
        .limit(DIGEST_TOP)
        .forEach(a -> body.append(String.format(Locale.ROOT, "- %s (%s): 7d %s · 30d %s%n",
            label(a), a.plan(), usd(a.total().last7()), usd(a.total().last30()))));
    try {
      notifier.send(String.format(Locale.ROOT, "[ExpressAi spend] daily digest — 7 days %s",
          usd(report.platform().last7())), body.toString());
      return true;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend] digest not sent: " + ex.getMessage());
      return false;
    }
  }

  private static String label(AccountSpend account) {
    return account.email() == null ? account.userId() : account.email();
  }

  private static String split(Map<String, Long> byFeature) {
    return byFeature.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
        .map(e -> "- " + e.getKey() + ": " + usd(e.getValue()))
        .collect(Collectors.joining(System.lineSeparator()));
  }

  static String usd(long micros) {
    return String.format(Locale.ROOT, "$%.2f", micros / 1_000_000d);
  }
}
