package com.expressai.domain.valuetype;

import java.time.LocalTime;
import java.util.Objects;

/** A single open–close window for one weekday of a bot's operating schedule. {@code open} must be
 *  strictly before {@code close}; both are wall-clock times interpreted in the bot's operating
 *  timezone. One window per day (split shifts are not modelled). */
public record DayHours(LocalTime open, LocalTime close) {

  public DayHours {
    Objects.requireNonNull(open, "open");
    Objects.requireNonNull(close, "close");
    if (!open.isBefore(close)) {
      throw new IllegalArgumentException("open (" + open + ") must be before close (" + close + ")");
    }
  }

  /** True when {@code time} falls within {@code [open, close)} — open inclusive, close exclusive. */
  public boolean contains(LocalTime time) {
    Objects.requireNonNull(time, "time");
    return !time.isBefore(open) && time.isBefore(close);
  }
}
