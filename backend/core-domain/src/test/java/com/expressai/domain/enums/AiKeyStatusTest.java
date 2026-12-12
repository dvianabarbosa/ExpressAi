package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AiKeyStatusTest {

  @Test
  void listIsPinned() {
    // account_ai_keys.status stores these names.
    assertThat(AiKeyStatus.values()).containsExactly(AiKeyStatus.ACTIVE, AiKeyStatus.FAILING);
  }
}
