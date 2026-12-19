// What the dashboard-wide AI allowance notice should say (spec ai-allowance). Pure and free of
// imports so the node test runner can load it directly.

export const WARN_PERCENT = 80;

const RANK: Record<string, number> = { FREE: 0, BASIC: 1, PRO: 2, BUSINESS: 3 };

export interface SpendBannerInput {
  capMicros: number | null;
  percentUsed: number;
  reached: boolean;
}

export type SpendBanner = { kind: "warn" | "reached"; canUpgrade: boolean };

/** `null` for an account with no allowance (uncapped or sponsored) and below the threshold.
 *  `canUpgrade` is true when checkout offers a plan above the current one, so the notice can say
 *  "upgrade" instead of only "resets on <date>". */
export function spendBanner(
  spend: SpendBannerInput,
  plan: string | undefined,
  checkoutPlans: string[] | undefined,
): SpendBanner | null {
  if (spend.capMicros == null || spend.percentUsed < WARN_PERCENT) return null;
  const rank = RANK[plan ?? "FREE"] ?? 0;
  const canUpgrade = (checkoutPlans ?? []).some((p) => (RANK[p] ?? 0) > rank);
  return { kind: spend.reached ? "reached" : "warn", canUpgrade };
}
