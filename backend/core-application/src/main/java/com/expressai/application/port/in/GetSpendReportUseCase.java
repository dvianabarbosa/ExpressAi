package com.expressai.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The operator's per-account spend report (spec 2026-09-25-account-spend-monitor §5). Amounts are
 *  micro-USD. */
public interface GetSpendReportUseCase {

  record Amounts(long today, long last7, long last30, long monthToDate) {

    public static final Amounts ZERO = new Amounts(0, 0, 0, 0);

    public Amounts plus(Amounts other) {
      return new Amounts(today + other.today, last7 + other.last7, last30 + other.last30,
          monthToDate + other.monthToDate);
    }

    public Amounts minus(Amounts other) {
      return new Amounts(today - other.today, last7 - other.last7, last30 - other.last30,
          monthToDate - other.monthToDate);
    }
  }

  /** One account. {@code byFeature} is the 30-day split, voice included; {@code voiceSeconds30d}
   *  is the raw minutes behind the VOICE_CALL line. {@code estimated} is the part of
   *  {@code total} that is backfilled estimate rather than measured. {@code ownerPaid} is what
   *  the account's own AI keys paid: it is in none of the other figures, which are what the
   *  platform paid. */
  record AccountSpend(String userId, String email, String plan, List<String> botNames,
      Amounts total, Map<String, Long> byFeature, long voiceSeconds30d, Amounts estimated,
      Amounts ownerPaid) {

    public AccountSpend(String userId, String email, String plan, List<String> botNames,
        Amounts total, Map<String, Long> byFeature, long voiceSeconds30d, Amounts estimated) {
      this(userId, email, plan, botNames, total, byFeature, voiceSeconds30d, estimated,
          Amounts.ZERO);
    }

    public AccountSpend(String userId, String email, String plan, List<String> botNames,
        Amounts total, Map<String, Long> byFeature, long voiceSeconds30d) {
      this(userId, email, plan, botNames, total, byFeature, voiceSeconds30d, Amounts.ZERO,
          Amounts.ZERO);
    }

    /** What was actually measured — the only part alerts act on. */
    public Amounts measured() {
      return total.minus(estimated);
    }
  }

  /** {@code accounts} is sorted by 30-day cost, highest first. {@code unattributed} is metered
   *  spend no scope claimed — a missed entry point, not a customer. {@code ownerPaid} is the
   *  total the owners' own keys paid, shown apart from {@code platform}. */
  record SpendReport(Instant generatedAt, Amounts platform, Amounts unattributed,
      List<AccountSpend> accounts, Amounts estimated, Amounts ownerPaid) {

    public SpendReport(Instant generatedAt, Amounts platform, Amounts unattributed,
        List<AccountSpend> accounts, Amounts estimated) {
      this(generatedAt, platform, unattributed, accounts, estimated, Amounts.ZERO);
    }

    public SpendReport(Instant generatedAt, Amounts platform, Amounts unattributed,
        List<AccountSpend> accounts) {
      this(generatedAt, platform, unattributed, accounts, Amounts.ZERO, Amounts.ZERO);
    }
  }

  SpendReport report();
}
