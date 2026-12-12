package com.expressai.domain.enums;

/**
 * Self-serve subscription tier for a {@code User} account, mirroring the published pricing page
 * (Free / €29 / €79 / Custom). Set by hand today — the same process as capability grants — until
 * Stripe subscription sync exists; see {@code V90__user_plans_and_generation.sql}.
 */
public enum AccountPlan {
  FREE,
  STARTER,
  PRO,
  CUSTOM
}
