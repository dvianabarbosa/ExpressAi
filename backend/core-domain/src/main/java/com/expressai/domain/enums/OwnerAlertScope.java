package com.expressai.domain.enums;

import java.util.Locale;

/** Which customer-activity events reach the owner's admin thread (spec
 *  2026-09-01-owner-conversation-alerts). HANDOFF events ignore NEW_ONLY — a handoff is the one
 *  event no scope hides; only {@code enabled=false} silences it. */
public enum OwnerAlertScope {
  ALL,
  NEW_ONLY,
  HANDOFF_ONLY;

  /** Null/unknown → ALL, so a hand-edited row can never make a bot fail to load. */
  public static OwnerAlertScope fromString(String raw) {
    if (raw == null) {
      return ALL;
    }
    try {
      return valueOf(raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      return ALL;
    }
  }
}
