package com.expressai.domain.enums;

import java.util.Locale;

/** The colours an assistant's pet avatar may wear (spec assistant-appearance, V126). The pet is
 *  the landing's {@code AssistantMascot}; the palettes themselves (body and ink tones) live only in
 *  the frontend, in {@code frontend/lib/assistant-pets.ts}, and the ids here MUST stay in step
 *  with that file — there is no shared artifact between the Java backend and the Next container,
 *  so {@code AssistantPetColorTest} pins the list. On the wire and in {@code bots.avatar_mascot}
 *  each colour is its lower-case name. */
public enum AssistantPetColor {
  GREEN,
  SKY,
  SUNFLOWER,
  CORAL,
  LILAC,
  TANGERINE,
  NIGHT;

  /** The lower-case id used on the wire and in the database. */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Parses a wire id. Unknown or blank values are rejected: a colour the frontend cannot draw
   *  must never be stored. */
  public static AssistantPetColor fromId(String id) {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("pet colour must not be blank");
    }
    for (AssistantPetColor c : values()) {
      if (c.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
        return c;
      }
    }
    throw new IllegalArgumentException("unknown pet colour: " + id);
  }
}
