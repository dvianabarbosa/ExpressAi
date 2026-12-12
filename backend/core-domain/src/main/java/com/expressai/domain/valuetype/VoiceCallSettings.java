package com.expressai.domain.valuetype;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;
import java.util.Set;

/** Per-bot voice-call configuration. Transfer is the escalation path to a human: a PSTN leg to
 *  the owner's mobile, offered only inside the configured window — a WhatsApp call cannot be
 *  transferred to another WhatsApp user, and ringing an owner at 22:00 is worse than taking a
 *  message. */
public record VoiceCallSettings(
    boolean enabled,
    String greetingName,
    String transferNumber,
    Set<DayOfWeek> transferDays,
    LocalTime transferFrom,
    LocalTime transferTo) {

  public VoiceCallSettings {
    transferDays = transferDays == null ? Set.of() : Set.copyOf(transferDays);
    Objects.requireNonNull(transferFrom, "transferFrom");
    Objects.requireNonNull(transferTo, "transferTo");
  }

  /** True when a human transfer may be attempted. A blank number disables it outright. */
  public boolean transferAvailableAt(DayOfWeek day, LocalTime localTime) {
    if (transferNumber == null || transferNumber.isBlank()) {
      return false;
    }
    if (!transferDays.contains(day)) {
      return false;
    }
    return !localTime.isBefore(transferFrom) && !localTime.isAfter(transferTo);
  }
}
