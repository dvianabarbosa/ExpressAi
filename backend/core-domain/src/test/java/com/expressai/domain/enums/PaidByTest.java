package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PaidByTest {

  @Test
  void listIsPinned() {
    // usage_events.paid_by stores these names, with PLATFORM as the column default.
    assertThat(PaidBy.values()).containsExactly(PaidBy.OWNER, PaidBy.PLATFORM);
  }
}
