package com.expressai.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Read side of the spend ledger for the admin report. Every sum is bucketed into the same four
 *  windows so one query per table answers the whole page. */
public interface SpendReportRepository {

  /** Lower bounds of the report windows (all inclusive, all end "now"). */
  record Windows(Instant todayStart, Instant last7Start, Instant last30Start, Instant monthStart) {

    /** The earliest bound — rows before it are in no window. */
    public Instant earliest() {
      return last30Start.isBefore(monthStart) ? last30Start : monthStart;
    }
  }

  /** Metered cost of one account (null = unattributed) and feature, in micro-USD.
   *  {@code estimated} rows are the V117 backfill for replies sent before metering.
   *  {@code ownerPaid} rows were paid with the owner's own AI key (spec ai-provider-keys): the
   *  platform paid nothing for them. */
  record FeatureSpend(String userId, String feature, long today, long last7, long last30,
      long monthToDate, boolean estimated, boolean ownerPaid) {

    public FeatureSpend(String userId, String feature, long today, long last7, long last30,
        long monthToDate, boolean estimated) {
      this(userId, feature, today, last7, last30, monthToDate, estimated, false);
    }

    public FeatureSpend(String userId, String feature, long today, long last7, long last30,
        long monthToDate) {
      this(userId, feature, today, last7, last30, monthToDate, false, false);
    }
  }

  /** Seconds of voice calls of one account per window. {@code ownerPaid} calls ran on the
   *  owner's own OpenAI key. */
  record VoiceSeconds(String userId, long today, long last7, long last30, long monthToDate,
      boolean ownerPaid) {

    public VoiceSeconds(String userId, long today, long last7, long last30, long monthToDate) {
      this(userId, today, last7, last30, monthToDate, false);
    }
  }

  record AccountInfo(String userId, String email, String plan, List<String> botNames) {}

  List<FeatureSpend> featureSpend(Windows windows);

  List<VoiceSeconds> voiceSeconds(Windows windows);

  /** Every account that owns a bot, plus any in {@code spendingUserIds} that no longer does —
   *  so an account with no metered spend yet still shows, at zero. */
  List<AccountInfo> accounts(Collection<String> spendingUserIds);
}
