package com.expressai.application.port.out;

import com.expressai.domain.entity.Integration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CalendarGateway {

  /** Google's alias for the connected account's default calendar. */
  String PRIMARY_CALENDAR = "primary";

  /**
   * The calendar every read and write for this integration goes to (calendar picker,
   * 2026-09-05). The ONE place the {@code primary} fallback lives: an integration with no chosen
   * calendar — every connection made before the picker existed — keeps using the account's
   * default calendar, exactly as before.
   */
  static String calendarIdOf(Integration integration) {
    return integration.calendarId().orElse(PRIMARY_CALENDAR);
  }

  List<CalendarEvent> listEvents(String accessToken, String calendarId, LocalDate date);

  /** The widest span one range read may cover. */
  int MAX_RANGE_DAYS = 31;

  /**
   * Single (recurrences expanded) events between {@code from} and {@code to}, ordered by start,
   * at most {@code max} of them (1..250). Refuses a range that is empty or longer than
   * {@link #MAX_RANGE_DAYS} days with an {@link IllegalArgumentException}.
   */
  List<CalendarEvent> listEvents(
      String accessToken, String calendarId, Instant from, Instant to, int max);

  /** One event by its Google id, or empty when the calendar has no such event. */
  Optional<CalendarEvent> getEvent(String accessToken, String calendarId, String eventId);

  /** Changes only the fields that are set on {@code patch}. Attendees are emailed the change
   *  ({@code sendUpdates=all}), which is why the owner agent gates it. */
  CalendarEvent updateEvent(
      String accessToken, String calendarId, String eventId, EventPatch patch);

  /** Deletes the event and tells its attendees ({@code sendUpdates=all}). */
  void deleteEvent(String accessToken, String calendarId, String eventId);

  CalendarEvent createEvent(String accessToken, String calendarId, NewEvent event);

  /** Every calendar on the connected account's list, writable or not; callers filter. */
  List<CalendarSummary> listCalendars(String accessToken);

  /** {@code attendees} are the other people's emails (the owner's own entry is left out). */
  record CalendarEvent(
      String id, String title, String start, String end, List<String> attendees) {
    public CalendarEvent(String id, String title, String start, String end) {
      this(id, title, start, end, List.of());
    }
  }

  /** What to change on an event; a null field is left as it is. {@code start} and {@code end}
   *  are local date-times ({@code YYYY-MM-DDTHH:MM}) in {@code timeZone}, set together. */
  record EventPatch(String title, String start, String end, String timeZone) {}

  record NewEvent(String title, LocalDate date, String startTime, String endTime, String timeZone) {}

  /** One entry of the account's calendar list. {@code writable} = accessRole owner or writer. */
  record CalendarSummary(String id, String name, boolean primary, boolean writable) {}
}
