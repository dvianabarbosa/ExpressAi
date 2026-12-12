package com.expressai.domain.enums;

import java.util.Locale;

/** The hair colours an assistant's pet avatar may wear (spec assistant-appearance, V131). The tones
 *  live only in the frontend ({@code PET_HAIR_COLORS} in {@code frontend/lib/assistant-pets.ts})
 *  and the ids here MUST stay in step with that list; {@code AssistantPetHairColorTest} pins it. On
 *  the wire and in {@code bots.avatar_hair_color} each colour is its lower-case name. */
public enum AssistantPetHairColor {
  BLOND,
  BROWN,
  BLACK,
  GINGER;

  /** The lower-case id used on the wire and in the database. */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Parses a wire id. Unknown or blank values are rejected: a colour the frontend cannot draw
   *  must never be stored. */
  public static AssistantPetHairColor fromId(String id) {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("pet hair colour must not be blank");
    }
    for (AssistantPetHairColor c : values()) {
      if (c.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
        return c;
      }
    }
    throw new IllegalArgumentException("unknown pet hair colour: " + id);
  }
}
