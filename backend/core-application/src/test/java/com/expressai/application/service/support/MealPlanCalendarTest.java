package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MealPlanCalendarTest {

  private static final Instant NOW = Instant.parse("2026-07-05T18:30:00Z");

  @Test
  void rendersAllDayEventsWithCrlfAndDeterministicUids() {
    String ics = new String(MealPlanCalendar.ics(List.of(
        new MealPlanCalendar.Event(LocalDate.parse("2026-07-06"), "Cena: lentejas"),
        new MealPlanCalendar.Event(LocalDate.parse("2026-07-09"), "Día Ana: cocido")),
        NOW), StandardCharsets.UTF_8);

    assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n");
    assertThat(ics).endsWith("END:VCALENDAR\r\n");
    assertThat(ics).contains("DTSTART;VALUE=DATE:20260706");
    assertThat(ics).contains("DTEND;VALUE=DATE:20260707");
    assertThat(ics).contains("SUMMARY:Cena: lentejas");
    assertThat(ics).contains("UID:mealplan-20260709@expressai.bot");
    assertThat(ics).contains("DTSTAMP:20260705T183000Z");
    assertThat(ics.split("BEGIN:VEVENT", -1)).hasSize(3);
  }

  @Test
  void escapesIcsTextCharactersInTitles() {
    String ics = new String(MealPlanCalendar.ics(List.of(
        new MealPlanCalendar.Event(LocalDate.parse("2026-07-06"), "Arroz, pollo; extra\\salsa")),
        NOW), StandardCharsets.UTF_8);

    assertThat(ics).contains("SUMMARY:Arroz\\, pollo\\; extra\\\\salsa");
  }

  @Test
  void parsesAndSortsToolArgs() {
    List<MealPlanCalendar.Event> events = MealPlanCalendar.parseEvents(Map.of(
        "events", List.of(
            Map.of("date", "2026-07-09", "title", " Cocido "),
            Map.of("date", "2026-07-06", "title", "Lentejas"))));

    assertThat(events).containsExactly(
        new MealPlanCalendar.Event(LocalDate.parse("2026-07-06"), "Lentejas"),
        new MealPlanCalendar.Event(LocalDate.parse("2026-07-09"), "Cocido"));
  }

  @Test
  void rejectsMalformedToolArgs() {
    assertThatThrownBy(() -> MealPlanCalendar.parseEvents(Map.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("'events'");
    assertThatThrownBy(() -> MealPlanCalendar.parseEvents(Map.of("events", List.of())))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> MealPlanCalendar.parseEvents(Map.of(
        "events", List.of(Map.of("date", "el lunes", "title", "Cena")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("YYYY-MM-DD");
    assertThatThrownBy(() -> MealPlanCalendar.parseEvents(Map.of(
        "events", List.of(Map.of("date", "2026-07-06", "title", "  ")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("title");
    assertThatThrownBy(() -> MealPlanCalendar.parseEvents(Map.of(
        "events", java.util.Collections.nCopies(
            15, Map.of("date", "2026-07-06", "title", "Cena")))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("at most");
  }
}
