package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AiKeyFailureReasonTest {

  @Test
  void listIsPinned() {
    // account_ai_keys.failing_reason stores these names (VARCHAR(16)).
    assertThat(AiKeyFailureReason.values()).containsExactly(
        AiKeyFailureReason.INVALID_KEY, AiKeyFailureReason.NO_CREDIT,
        AiKeyFailureReason.PERMISSION);
    for (AiKeyFailureReason reason : AiKeyFailureReason.values()) {
      assertThat(reason.name().length()).isLessThanOrEqualTo(16);
    }
  }
}
