package com.expressai.domain.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AssistantPetHairColorTest {

  @Test
  void idsMatchTheFrontendPetHairColors() {
    // Must equal PET_HAIR_COLORS in frontend/lib/assistant-pets.ts, in the same order.
    assertThat(AssistantPetHairColor.values())
        .extracting(AssistantPetHairColor::id)
        .containsExactly("blond", "brown", "black", "ginger");
  }

  @Test
  void rejectsUnknownAndBlankIds() {
    assertThat(AssistantPetHairColor.fromId(" Ginger ")).isEqualTo(AssistantPetHairColor.GINGER);
    assertThatThrownBy(() -> AssistantPetHairColor.fromId("green"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("green");
    assertThatThrownBy(() -> AssistantPetHairColor.fromId(" "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> AssistantPetHairColor.fromId(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
