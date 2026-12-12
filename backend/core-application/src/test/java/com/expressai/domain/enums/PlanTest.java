package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PlanTest {

  @Test
  void freeTierHasOneBotAndOneHundredMessages() {
    assertThat(Plan.FREE.maxBots()).isEqualTo(1);
    assertThat(Plan.FREE.monthlyMessageLimit()).isEqualTo(100);
    assertThat(Plan.FREE.unlimitedBots()).isFalse();
    assertThat(Plan.FREE.unlimitedMessages()).isFalse();
    assertThat(Plan.FREE.allows(PlanFeature.ORDERS_PAYMENTS)).isFalse();
  }

  @Test
  void proUnlocksOrdersRemindersAndSurveys() {
    assertThat(Plan.PRO.maxBots()).isEqualTo(3);
    assertThat(Plan.PRO.monthlyMessageLimit()).isEqualTo(5_000);
    assertThat(Plan.PRO.allows(PlanFeature.ORDERS_PAYMENTS)).isTrue();
    assertThat(Plan.PRO.allows(PlanFeature.REMINDERS)).isTrue();
    assertThat(Plan.PRO.allows(PlanFeature.SURVEYS)).isTrue();
  }

  @Test
  void businessIsUnlimited() {
    assertThat(Plan.BUSINESS.unlimitedBots()).isTrue();
    assertThat(Plan.BUSINESS.unlimitedMessages()).isTrue();
  }
}
