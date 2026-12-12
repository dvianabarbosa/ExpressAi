package com.expressai.application.service;

import com.expressai.domain.enums.AccountPlan;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The monthly generation ceilings per plan. Configuration, not code: the numbers ship as
 *  defaults and can be changed per environment without a build. -1 means unlimited. */
@Component
public class InstagramLabQuotas {

  private final Map<AccountPlan, Integer> quotas;

  public InstagramLabQuotas(
      @Value("${expressai.instagram-lab.monthly-quota.FREE:10}") int free,
      @Value("${expressai.instagram-lab.monthly-quota.STARTER:60}") int starter,
      @Value("${expressai.instagram-lab.monthly-quota.PRO:200}") int pro,
      @Value("${expressai.instagram-lab.monthly-quota.CUSTOM:-1}") int custom) {
    this.quotas = Map.of(AccountPlan.FREE, free, AccountPlan.STARTER, starter,
        AccountPlan.PRO, pro, AccountPlan.CUSTOM, custom);
  }

  /** -1 = unlimited. */
  public int monthlyQuota(AccountPlan plan) {
    return quotas.get(plan);
  }

  public boolean unlimited(AccountPlan plan) {
    return quotas.get(plan) < 0;
  }

  /** The UTC start of the current calendar month — the counter's window. */
  public static Instant monthStartUtc(Instant now) {
    return now.atZone(ZoneOffset.UTC).with(TemporalAdjusters.firstDayOfMonth())
        .truncatedTo(ChronoUnit.DAYS).toInstant();
  }
}
