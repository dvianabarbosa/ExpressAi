package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import org.junit.jupiter.api.Test;

class PetLookTest {

  @Test
  void hairWithoutHairColorIsRejected() {
    assertThatThrownBy(() -> new PetLook(AssistantPetColor.SKY, AssistantPetHair.LONG, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void hairColorWithoutHairIsRejected() {
    assertThatThrownBy(
            () -> new PetLook(AssistantPetColor.SKY, null, AssistantPetHairColor.BLOND, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void glassesAloneAreValid() {
    PetLook look = new PetLook(AssistantPetColor.SKY, null, null, AssistantPetGlasses.ROUND);
    assertThat(look.glasses()).isEqualTo(AssistantPetGlasses.ROUND);
    assertThat(look.hair()).isNull();
  }

  @Test
  void aFullLookIsValid() {
    PetLook look =
        new PetLook(
            AssistantPetColor.SKY,
            AssistantPetHair.LONG,
            AssistantPetHairColor.BLOND,
            AssistantPetGlasses.ROUND);
    assertThat(look.hairColor()).isEqualTo(AssistantPetHairColor.BLOND);
  }

  @Test
  void colorIsRequired() {
    assertThatThrownBy(() -> new PetLook(null, null, null, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void plainHasNoAccessories() {
    PetLook look = PetLook.plain(AssistantPetColor.CORAL);
    assertThat(look.color()).isEqualTo(AssistantPetColor.CORAL);
    assertThat(look.hair()).isNull();
    assertThat(look.hairColor()).isNull();
    assertThat(look.glasses()).isNull();
  }
}
