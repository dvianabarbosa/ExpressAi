package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AssistantPetColorTest {

  @Test
  void idsMatchTheFrontendPetColours() {
    // Must equal PET_COLORS in frontend/lib/assistant-pets.ts, in the same order.
    assertThat(AssistantPetColor.values())
        .extracting(AssistantPetColor::id)
        .containsExactly("green", "sky", "sunflower", "coral", "lilac", "tangerine", "night");
  }

  @Test
  void parsesIdsCaseInsensitively() {
    assertThat(AssistantPetColor.fromId("coral")).isEqualTo(AssistantPetColor.CORAL);
    assertThat(AssistantPetColor.fromId(" Sky ")).isEqualTo(AssistantPetColor.SKY);
  }

  @Test
  void rejectsUnknownAndBlankIds() {
    assertThatThrownBy(() -> AssistantPetColor.fromId("magenta"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("magenta");
    assertThatThrownBy(() -> AssistantPetColor.fromId(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AssistantPetColor.fromId(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
