package com.expressai.domain.valuetype;

import com.expressai.domain.enums.AssistantPetColor;
import com.expressai.domain.enums.AssistantPetGlasses;
import com.expressai.domain.enums.AssistantPetHair;
import com.expressai.domain.enums.AssistantPetHairColor;
import java.util.Objects;

/** The whole look of an assistant's pet avatar (spec assistant-appearance): a body colour plus an
 *  optional hairstyle with its colour and optional glasses. Saved and cleared as one unit.
 *
 *  <p>{@code hair} and {@code hairColor} are both set or both null; {@code glasses} may be null. */
public record PetLook(
    AssistantPetColor color,
    AssistantPetHair hair,
    AssistantPetHairColor hairColor,
    AssistantPetGlasses glasses) {

  public PetLook {
    Objects.requireNonNull(color, "color");
    if ((hair == null) != (hairColor == null)) {
      throw new IllegalArgumentException(
          "pet hair and hair colour must be given together or not at all");
    }
  }

  /** The look from before accessories existed: a colour and nothing else. */
  public static PetLook plain(AssistantPetColor color) {
    return new PetLook(color, null, null, null);
  }
}
