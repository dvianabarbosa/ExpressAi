package com.expressai.application.service.support;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Builds the meal-plan iCalendar (.ics) file and parses the LLM's
 *  {@code send_meal_plan_calendar} tool arguments into typed events.
 *
 *  <p>Events are all-day (DTSTART;VALUE=DATE) — no VTIMEZONE needed, and the dinner shows at the
 *  top of the day in Google/Apple Calendar. UIDs are deterministic per date, so re-importing an
 *  updated plan replaces that day's entry instead of duplicating it. */
public final class MealPlanCalendar {

  /** Hard cap on events per file — a plan covers at most two weeks. */
  public static final int MAX_EVENTS = 14;

  private static final DateTimeFormatter ICS_DATE = DateTimeFormatter.BASIC_ISO_DATE;
  private static final DateTimeFormatter ICS_STAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

  /** One planned dinner: the day and a short title (the dish). */
  public record Event(LocalDate date, String title) {}

  private MealPlanCalendar() {}

  /** Renders the events as a VCALENDAR. CRLF line endings per RFC 5545. */
  public static byte[] ics(List<Event> events, Instant now) {
    StringBuilder sb = new StringBuilder();
    line(sb, "BEGIN:VCALENDAR");
    line(sb, "VERSION:2.0");
    line(sb, "PRODID:-//ExpressAi//MealPlanner//ES");
    line(sb, "CALSCALE:GREGORIAN");
    line(sb, "METHOD:PUBLISH");
    String stamp = ICS_STAMP.format(now);
    for (Event event : events) {
      line(sb, "BEGIN:VEVENT");
      line(sb, "UID:mealplan-" + ICS_DATE.format(event.date()) + "@expressai.bot");
      line(sb, "DTSTAMP:" + stamp);
      line(sb, "DTSTART;VALUE=DATE:" + ICS_DATE.format(event.date()));
      line(sb, "DTEND;VALUE=DATE:" + ICS_DATE.format(event.date().plusDays(1)));
      line(sb, "SUMMARY:" + escape(event.title()));
      line(sb, "END:VEVENT");
    }
    line(sb, "END:VCALENDAR");
    return sb.toString().getBytes(StandardCharsets.UTF_8);
  }

  /** Parses the tool-call args ({@code events: [{date, title}]}) into sorted events. Throws
   *  {@link IllegalArgumentException} with a model-actionable message on any malformed input. */
  public static List<Event> parseEvents(Map<String, Object> args) {
    Object raw = args == null ? null : args.get("events");
    if (!(raw instanceof List<?> list) || list.isEmpty()) {
      throw new IllegalArgumentException(
          "'events' (non-empty array of {date, title}) is required");
    }
    if (list.size() > MAX_EVENTS) {
      throw new IllegalArgumentException("at most " + MAX_EVENTS + " events are allowed");
    }
    List<Event> events = new ArrayList<>(list.size());
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> map)) {
        throw new IllegalArgumentException("each event must be an object with date and title");
      }
      Object dateRaw = map.get("date");
      Object titleRaw = map.get("title");
      if (dateRaw == null || titleRaw == null || titleRaw.toString().isBlank()) {
        throw new IllegalArgumentException("each event needs a date (YYYY-MM-DD) and a title");
      }
      LocalDate date;
      try {
        date = LocalDate.parse(dateRaw.toString().trim());
      } catch (DateTimeParseException ex) {
        throw new IllegalArgumentException(
            "invalid event date '" + dateRaw + "' — use YYYY-MM-DD");
      }
      events.add(new Event(date, titleRaw.toString().trim()));
    }
    events.sort(Comparator.comparing(Event::date));
    return List.copyOf(events);
  }

  /** RFC 5545 TEXT escaping: backslash, semicolon, comma, newline. */
  private static String escape(String value) {
    return value
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\r\n", "\\n")
        .replace("\n", "\\n");
  }

  private static void line(StringBuilder sb, String content) {
    sb.append(content).append("\r\n");
  }
}
