package com.expressai.domain.enums;

/**
 * Account-plan-gated capabilities, unlocked by a subscription {@link Plan}. Distinct from a bot's
 * per-bot {@code capabilities} (which gate vertical features like food ordering): plan features
 * gate dashboard functionality by billing tier, account-wide.
 */
public enum PlanFeature {
  APPOINTMENTS,
  ORDERS_PAYMENTS,
  REMINDERS,
  SURVEYS
}
