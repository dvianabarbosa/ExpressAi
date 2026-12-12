package com.expressai.domain.valuetype;

/**
 * Per-bot configuration for the referral marketing campaign. Stored as JSON on the bot. All the
 * knobs that used to be hardcoded once live here so each bot runs (or doesn't run) its
 * own campaign.
 *
 * <p>Two tiers, both off by default:
 * <ul>
 *   <li><b>Discounts</b> — the referee's first-order discount and the referrer's reward when that
 *       order completes (with an anti-farming reward cap and a daily new-referral circuit breaker).
 *   <li><b>Reminder milestone</b> — the referrer earns a {@link #milestoneRewardLabel} (e.g. a free
 *       Monday menu) once {@link #reminderMilestoneSize} of their referees activate the daily
 *       reminder; optionally restricted to referees whose number starts with
 *       {@link #milestoneRequiredPhonePrefix} (e.g. "+34").
 * </ul>
 *
 * <p>Percentages are 1..100; counts are non-negative (0 = unlimited cap / no daily limit). Blank
 * template/label/prefix values are normalised to null.
 */
public record ReferralCampaignSettings(
    boolean enabled,
    int refereeDiscountPercent,
    int referrerRewardPercent,
    int referrerRewardCapPerMonth,
    int maxNewReferralsPerDay,
    String referrerRewardTemplate,
    boolean reminderMilestoneEnabled,
    int reminderMilestoneSize,
    String milestoneRewardLabel,
    String milestoneRequiredPhonePrefix,
    String milestoneRewardTemplate) {

  public ReferralCampaignSettings {
    refereeDiscountPercent = requirePercent(refereeDiscountPercent, "refereeDiscountPercent");
    referrerRewardPercent = requirePercent(referrerRewardPercent, "referrerRewardPercent");
    if (referrerRewardCapPerMonth < 0) {
      throw new IllegalArgumentException("referrerRewardCapPerMonth must be >= 0");
    }
    if (maxNewReferralsPerDay < 0) {
      throw new IllegalArgumentException("maxNewReferralsPerDay must be >= 0");
    }
    if (reminderMilestoneSize < 1) {
      throw new IllegalArgumentException("reminderMilestoneSize must be >= 1");
    }
    referrerRewardTemplate = blankToNull(referrerRewardTemplate);
    milestoneRewardLabel = blankToNull(milestoneRewardLabel);
    milestoneRequiredPhonePrefix = blankToNull(milestoneRequiredPhonePrefix);
    milestoneRewardTemplate = blankToNull(milestoneRewardTemplate);
  }

  /** The campaign turned off, with sensible defaults the UI can pre-fill. */
  public static ReferralCampaignSettings disabled() {
    return new ReferralCampaignSettings(
        false, 10, 10, 10, 25, null, false, 10, null, null, null);
  }

  /** True when the referee must hold a number starting with a specific prefix to count toward the
   *  reminder milestone. */
  public boolean hasMilestonePhonePrefix() {
    return milestoneRequiredPhonePrefix != null;
  }

  private static int requirePercent(int value, String field) {
    if (value < 1 || value > 100) {
      throw new IllegalArgumentException(field + " must be 1..100");
    }
    return value;
  }

  private static String blankToNull(String value) {
    return (value == null || value.isBlank()) ? null : value.trim();
  }
}
