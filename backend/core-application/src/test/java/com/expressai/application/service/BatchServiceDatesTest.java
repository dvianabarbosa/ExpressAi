package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BatchServiceDatesTest {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  private static final Instant CREATED = Instant.parse("2026-04-01T00:00:00Z");

  private static Bot foodBot(boolean withWeekdaySchedule) {
    Bot bot = Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Kitchen", "p", CREATED);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", CREATED);
    if (withWeekdaySchedule) {
      Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
      DayHours window = new DayHours(LocalTime.of(8, 0), LocalTime.of(18, 0));
      schedule.put(DayOfWeek.MONDAY, window);
      schedule.put(DayOfWeek.TUESDAY, window);
      schedule.put(DayOfWeek.WEDNESDAY, window);
      schedule.put(DayOfWeek.THURSDAY, window);
      schedule.put(DayOfWeek.FRIDAY, window);
      bot.configureOperatingHours(true, "Europe/Madrid", schedule, CREATED);
    }
    return bot;
  }

  @Test
  void fridayAfterCutoffWithWeekdayScheduleAcceptsForMonday() {
    // 2026-04-24 is a Friday; 11:00 Madrid (CEST, UTC+2) is past the 10:00 cutoff → tomorrow is
    // Saturday (closed) → next open day is Monday 2026-04-27.
    Bot bot = foodBot(true);
    Instant fridayAfterCutoff = Instant.parse("2026-04-24T09:00:00Z");

    assertThat(BatchServiceDates.accepting(bot, fridayAfterCutoff, MADRID))
        .isEqualTo(LocalDate.of(2026, 4, 27));
  }

  @Test
  void weekendBeforeCutoffWithWeekdayScheduleAcceptsForMonday() {
    // 2026-04-25 Saturday 09:00 Madrid (before cutoff) — Saturday is closed → Monday.
    Bot bot = foodBot(true);
    Instant saturdayMorning = Instant.parse("2026-04-25T07:00:00Z");

    assertThat(BatchServiceDates.accepting(bot, saturdayMorning, MADRID))
        .isEqualTo(LocalDate.of(2026, 4, 27));
  }

  @Test
  void withoutOperatingHoursFridayAfterCutoffStillAcceptsForSaturday() {
    // No schedule → unchanged legacy behaviour: tomorrow after cutoff, weekends included.
    Bot bot = foodBot(false);
    Instant fridayAfterCutoff = Instant.parse("2026-04-24T09:00:00Z");

    assertThat(BatchServiceDates.accepting(bot, fridayAfterCutoff, MADRID))
        .isEqualTo(LocalDate.of(2026, 4, 25));
  }
}
