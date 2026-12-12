package com.expressai.domain.valuetype;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/** A temporary closure: the business takes no deliveries, pickups or appointments between
 *  {@code start} and {@code end} inclusive, returning on {@link #returnDate()}.
 *
 *  <p>{@code end} is the LAST CLOSED DAY, not the return day — the whole feature's off-by-one
 *  lives here and nowhere else. {@code zone} is the business-local zone the window's dates are
 *  read in; {@link #isActiveOn} is a pure date comparison, so callers holding an
 *  {@link java.time.Instant} must resolve it to a local date in this zone first (see
 *  {@code Bot.onVacationAt}).
 *
 *  <p>{@code note} is the owner's optional free text, woven verbatim into what the bot tells
 *  customers ("volvemos el 1 de septiembre con la carta de siempre"). Blank input normalises to
 *  {@code null}. */
public record VacationWindow(LocalDate start, LocalDate end, ZoneId zone, String note) {

  public VacationWindow {
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(end, "end");
    Objects.requireNonNull(zone, "zone");
    if (end.isBefore(start)) {
      throw new IllegalArgumentException("vacation end must not be before start");
    }
    note = (note == null || note.isBlank()) ? null : note.trim();
  }

  /** True when the business is closed on {@code date}. Both ends inclusive. */
  public boolean isActiveOn(LocalDate date) {
    Objects.requireNonNull(date, "date");
    return !date.isBefore(start) && !date.isAfter(end);
  }

  /** The first day back in service — the day after the last closed day. */
  public LocalDate returnDate() {
    return end.plusDays(1);
  }

  /** True once {@code today} is past the closure, so the window can be shown as finished. */
  public boolean hasExpired(LocalDate today) {
    Objects.requireNonNull(today, "today");
    return today.isAfter(end);
  }
}
