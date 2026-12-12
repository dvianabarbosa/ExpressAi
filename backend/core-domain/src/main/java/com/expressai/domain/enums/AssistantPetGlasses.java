package com.expressai.domain.enums;

import java.util.Locale;

/** The glasses an assistant's pet avatar may wear (spec assistant-appearance, V131). The frames
 *  live only in the frontend ({@code PET_GLASSES} in {@code frontend/lib/assistant-pets.ts}) and
 *  the ids here MUST stay in step with that list; {@code AssistantPetGlassesTest} pins it. On the
 *  wire and in {@code bots.avatar_glasses} each pair is its lower-case name; none is {@code null}. */
public enum AssistantPetGlasses {
  ROUND,
  SQUARE;

  /** The lower-case id used on the wire and in the database. */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Parses a wire id. Unknown or blank values are rejected: glasses the frontend cannot draw
   *  must never be stored. */
  public static AssistantPetGlasses fromId(String id) {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("pet glasses must not be blank");
    }
    for (AssistantPetGlasses g : values()) {
      if (g.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
        return g;
      }
    }
    throw new IllegalArgumentException("unknown pet glasses: " + id);
  }
}
