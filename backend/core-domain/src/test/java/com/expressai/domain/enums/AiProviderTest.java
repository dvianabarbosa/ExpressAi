package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AiProviderTest {

  @Test
  void listIsPinned() {
    // account_ai_keys.provider stores these names; adding one is a deliberate decision.
    assertThat(AiProvider.values())
        .containsExactly(AiProvider.ANTHROPIC, AiProvider.OPENAI, AiProvider.GEMINI);
  }
}
