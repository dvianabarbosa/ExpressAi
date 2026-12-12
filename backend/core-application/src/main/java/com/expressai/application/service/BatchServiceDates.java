package com.expressai.application.service;

import com.expressai.domain.entity.Bot;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Resolves which bot-local delivery day a batch-pre-order operation concerns, single-sourcing the
 *  cutoff arithmetic shared by the pledge, settle, and status flows so the customer-facing count
 *  and the owner-facing count never drift.
 *
 *  <p>The bot's same-day order cutoff is the day boundary: pledges placed after it count toward the
 *  next day. The timezone is the order cutoff's, then the daily reminder's, falling back to the app
 *  default. */
final class BatchServiceDates {

  private BatchServiceDates() {}

  static ZoneId zoneFor(Bot bot, ZoneId defaultZone) {
    return bot.orderCutoffTimezone()
        .or(bot::dailyReminderTimezone)
        .map(ZoneId::of)
        .orElse(defaultZone);
  }

  /** The day new pledges currently count toward — today, or tomorrow once the cutoff has passed,
   *  then advanced to the next open day so pledges never accrue to a day the kitchen is closed.
   *  This is the day a tapping customer sees their running total against, and the day the owner's
   *  live status reflects. */
  static LocalDate accepting(Bot bot, Instant now, ZoneId defaultZone) {
    ZonedDateTime localNow = now.atZone(zoneFor(bot, defaultZone));
    LocalDate today = localNow.toLocalDate();
    LocalDate candidate = pastCutoff(bot, localNow) ? today.plusDays(1) : today;
    return bot.nextOpenDay(candidate);
  }

  /** The day whose cutoff most recently passed — today once we're at/after the cutoff, else
   *  yesterday. This is the day the settle job closes, so a backend down across the cutoff still
   *  settles it on the next tick. */
  static LocalDate settling(Bot bot, Instant now, ZoneId defaultZone) {
    ZonedDateTime localNow = now.atZone(zoneFor(bot, defaultZone));
    LocalDate today = localNow.toLocalDate();
    return pastCutoff(bot, localNow) ? today : today.minusDays(1);
  }

  private static boolean pastCutoff(Bot bot, ZonedDateTime localNow) {
    if (!bot.orderCutoffEnabled() || bot.orderCutoffHour().isEmpty()) {
      return false;
    }
    LocalTime cutoff = LocalTime.of(bot.orderCutoffHour().get(), bot.orderCutoffMinute().orElse(0));
    return !localNow.toLocalTime().isBefore(cutoff);
  }
}
