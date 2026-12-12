package com.expressai.domain.enums;

import java.util.Locale;

/** The hairstyles an assistant's pet avatar may wear (spec assistant-appearance, V131). The shapes
 *  live only in the frontend ({@code PET_HAIRS} in {@code frontend/lib/assistant-pets.ts}) and the
 *  ids here MUST stay in step with that list; {@code AssistantPetHairTest} pins it. On the wire and
 *  in {@code bots.avatar_hair} each style is its lower-case name; no style is {@code null}. */
public enum AssistantPetHair {
  LONG,
  CURLY,
  BUN;

  /** The lower-case id used on the wire and in the database. */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Parses a wire id. Unknown or blank values are rejected: a style the frontend cannot draw
   *  must never be stored. */
  public static AssistantPetHair fromId(String id) {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("pet hair must not be blank");
    }
    for (AssistantPetHair h : values()) {
      if (h.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
        return h;
      }
    }
    throw new IllegalArgumentException("unknown pet hair: " + id);
  }
}
