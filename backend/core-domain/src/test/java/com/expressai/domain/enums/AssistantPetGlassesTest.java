package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AssistantPetGlassesTest {

  @Test
  void idsMatchTheFrontendPetGlasses() {
    // Must equal PET_GLASSES in frontend/lib/assistant-pets.ts, in the same order.
    assertThat(AssistantPetGlasses.values())
        .extracting(AssistantPetGlasses::id)
        .containsExactly("round", "square");
  }

  @Test
  void rejectsUnknownAndBlankIds() {
    assertThat(AssistantPetGlasses.fromId(" Square ")).isEqualTo(AssistantPetGlasses.SQUARE);
    assertThatThrownBy(() -> AssistantPetGlasses.fromId("aviator"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("aviator");
    assertThatThrownBy(() -> AssistantPetGlasses.fromId(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AssistantPetGlasses.fromId(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
