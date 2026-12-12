package com.expressai.domain.enums;

/** Lifecycle of a bot's voice line on Meta: {@code calling.voicemail} plus, since the self-serve
 *  switch (2026-10-15), the call button itself ({@code calling.status}, SIP, codecs, hours).
 *  NULL in the column (and {@code VoicemailProvisioning.NONE} in the domain) means nothing was
 *  ever requested, or the line was turned off again. PENDING and DISABLING are the two requests
 *  a run picks up: PENDING turns the line on, DISABLING turns the call button off. */
public enum VoicemailStatus {
  PENDING, READY, FAILED, DISABLING;

  public static VoicemailStatus fromString(String raw) {
    return raw == null || raw.isBlank() ? null : valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
  }
}
