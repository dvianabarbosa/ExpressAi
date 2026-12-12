package com.expressai.domain.enums;

import java.util.Set;

/**
 * Self-serve subscription tier for an account (a {@code User}). Carries the plan's hard limits and
 * the set of {@link PlanFeature}s it unlocks. A limit of {@code -1} means unlimited. The numbers
 * mirror the public pricing page (Gratis / Básico / Pro / Business).
 */
public enum Plan {
  FREE(1, 100, Set.of()),
  BASIC(1, 1_000, Set.of(PlanFeature.APPOINTMENTS)),
  PRO(
      3,
      5_000,
      Set.of(
          PlanFeature.APPOINTMENTS,
          PlanFeature.ORDERS_PAYMENTS,
          PlanFeature.REMINDERS,
          PlanFeature.SURVEYS)),
  BUSINESS(
      -1,
      -1,
      Set.of(
          PlanFeature.APPOINTMENTS,
          PlanFeature.ORDERS_PAYMENTS,
          PlanFeature.REMINDERS,
          PlanFeature.SURVEYS));

  private final int maxBots;
  private final int monthlyMessageLimit;
  private final Set<PlanFeature> features;

  Plan(int maxBots, int monthlyMessageLimit, Set<PlanFeature> features) {
    this.maxBots = maxBots;
    this.monthlyMessageLimit = monthlyMessageLimit;
    this.features = Set.copyOf(features);
  }

  public int maxBots() {
    return maxBots;
  }

  public int monthlyMessageLimit() {
    return monthlyMessageLimit;
  }

  public boolean unlimitedBots() {
    return maxBots < 0;
  }

  public boolean unlimitedMessages() {
    return monthlyMessageLimit < 0;
  }

  public boolean allows(PlanFeature feature) {
    return features.contains(feature);
  }
}
