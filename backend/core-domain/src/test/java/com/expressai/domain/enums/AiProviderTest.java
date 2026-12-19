package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AiProviderTest {

  @Test
  void listIsPinned() {
    // Adding a provider is a deliberate decision: it needs a key setting and an allowance rule.
    assertThat(AiProvider.values())
        .containsExactly(AiProvider.ANTHROPIC, AiProvider.OPENAI, AiProvider.GEMINI);
  }
}
