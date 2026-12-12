package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ReferralCampaignSettingsTest {

  @Test
  void disabledHasValidDefaults() {
    ReferralCampaignSettings s = ReferralCampaignSettings.disabled();
    assertThat(s.enabled()).isFalse();
    assertThat(s.refereeDiscountPercent()).isEqualTo(10);
    assertThat(s.reminderMilestoneSize()).isEqualTo(10);
    assertThat(s.hasMilestonePhonePrefix()).isFalse();
  }

  @Test
  void normalisesBlankStringsToNull() {
    ReferralCampaignSettings s = new ReferralCampaignSettings(
        true, 10, 15, 0, 0, "  ", true, 5, "", "  +34 ", "tpl");
    assertThat(s.referrerRewardTemplate()).isNull();
    assertThat(s.milestoneRewardLabel()).isNull();
    assertThat(s.milestoneRequiredPhonePrefix()).isEqualTo("+34");
    assertThat(s.hasMilestonePhonePrefix()).isTrue();
    assertThat(s.milestoneRewardTemplate()).isEqualTo("tpl");
  }

  @Test
  void rejectsInvalidValues() {
    assertThatThrownBy(() -> new ReferralCampaignSettings(
        true, 0, 10, 10, 25, null, false, 10, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("refereeDiscountPercent");
    assertThatThrownBy(() -> new ReferralCampaignSettings(
        true, 10, 101, 10, 25, null, false, 10, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("referrerRewardPercent");
    assertThatThrownBy(() -> new ReferralCampaignSettings(
        true, 10, 10, -1, 25, null, false, 10, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("referrerRewardCapPerMonth");
    assertThatThrownBy(() -> new ReferralCampaignSettings(
        true, 10, 10, 10, -1, null, false, 10, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxNewReferralsPerDay");
    assertThatThrownBy(() -> new ReferralCampaignSettings(
        true, 10, 10, 10, 25, null, true, 0, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("reminderMilestoneSize");
  }
}
