package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AssistantPetHairTest {

  @Test
  void idsMatchTheFrontendPetHairs() {
    // Must equal PET_HAIRS in frontend/lib/assistant-pets.ts, in the same order.
    assertThat(AssistantPetHair.values())
        .extracting(AssistantPetHair::id)
        .containsExactly("long", "curly", "bun");
  }

  @Test
  void rejectsUnknownAndBlankIds() {
    assertThat(AssistantPetHair.fromId(" Bun ")).isEqualTo(AssistantPetHair.BUN);
    assertThatThrownBy(() -> AssistantPetHair.fromId("mohawk"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("mohawk");
    assertThatThrownBy(() -> AssistantPetHair.fromId(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AssistantPetHair.fromId(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
