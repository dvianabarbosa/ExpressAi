package com.expressai.domain.enums;

import java.util.Locale;

/** A bot's vertical / use case — the sharing boundary for automations. An automation built for one
 *  bot is offered to other bots in the same category (e.g. an HR onboarding automation to every
 *  {@link #HR} bot). Every bot is categorised; {@link #GENERAL} is the default until a more specific
 *  vertical is assigned. Extended in code as new verticals gain automations. */
public enum BotCategory {
  GENERAL,
  FOOD,
  HR,
  HAIRDRESSER;

  /** Parses a category key, defaulting blank/null to {@link #GENERAL} and rejecting unknown values. */
  public static BotCategory fromString(String value) {
    if (value == null || value.isBlank()) {
      return GENERAL;
    }
    try {
      return BotCategory.valueOf(value.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("unknown bot category: " + value);
    }
  }
}
