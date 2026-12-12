package com.expressai.external.google;

import com.expressai.application.port.out.CalendarGateway;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class GoogleCalendarGateway implements CalendarGateway {

  /** Calendar ids carry {@code @} and, for Google's built-in calendars, {@code #}: the id is
   *  passed as a template variable so the builder percent-encodes it (strict encoding is the
   *  RestClient default), never spliced into the path string. */
  private static final String EVENTS_PATH = "/calendars/{calendarId}/events";
  private static final String EVENT_PATH = "/calendars/{calendarId}/events/{eventId}";
  private static final String CALENDAR_LIST_PATH = "/users/me/calendarList";
  /** Pages followed by one range read; short pages are rare, so this only bounds a runaway. */
  private static final int MAX_PAGES = 10;

  private final RestClient client;

  public GoogleCalendarGateway(RestClient googleCalendarRestClient) {
    this.client = googleCalendarRestClient;
  }

  @Override
  public List<CalendarEvent> listEvents(String accessToken, String calendarId, LocalDate date) {
    String timeMin = date + "T00:00:00";
    String timeMax = date + "T23:59:59";

    EventsResponse response = client.get()
        .uri(uriBuilder -> uriBuilder.path(EVENTS_PATH)
            .queryParam("timeMin", timeMin)
            .queryParam("timeMax", timeMax)
            .queryParam("singleEvents", "true")
            .queryParam("orderBy", "startTime")
            .build(calendarId))
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(EventsResponse.class);

    if (response == null || response.items == null) return List.of();
    List<CalendarEvent> out = new ArrayList<>(response.items.size());
    for (EventItem item : response.items) {
      out.add(new CalendarEvent(
          item.id,
          item.summary == null || item.summary.isBlank() ? "(No title)" : item.summary,
          item.start == null ? null : firstNonNull(item.start.dateTime, item.start.date),
          item.end == null ? null : firstNonNull(item.end.dateTime, item.end.date)));
    }
    return out;
  }

  @Override
  public List<CalendarEvent> listEvents(
      String accessToken, String calendarId, Instant from, Instant to, int max) {
    // Two hours of slack: a 31-calendar-day span across a clock change is 31 days ± 1 hour long.
    if (!to.isAfter(from)
        || Duration.between(from, to).compareTo(Duration.ofDays(MAX_RANGE_DAYS).plusHours(2)) > 0) {
      throw new IllegalArgumentException(
          "a calendar read covers at most " + MAX_RANGE_DAYS + " days and must end after it starts");
    }
    String timeMin = from.truncatedTo(ChronoUnit.SECONDS).toString();
    String timeMax = to.truncatedTo(ChronoUnit.SECONDS).toString();
    int limit = Math.max(1, Math.min(max, 250));

    // Google may return a page shorter than maxResults (even an empty one) while more events
    // remain, so a single page could tell the owner a busy day is free. Follow nextPageToken until
    // `limit` events are in hand or Google says there are no more.
    List<CalendarEvent> out = new ArrayList<>();
    String pageToken = null;
    for (int page = 0; page < MAX_PAGES; page++) {
      final String token = pageToken;
      final int want = limit - out.size();
      EventsResponse response = client.get()
          .uri(uriBuilder -> {
            uriBuilder.path(EVENTS_PATH)
                .queryParam("timeMin", timeMin)
                .queryParam("timeMax", timeMax)
                .queryParam("singleEvents", "true")
                .queryParam("orderBy", "startTime")
                .queryParam("maxResults", want);
            if (token != null) uriBuilder.queryParam("pageToken", token);
            return uriBuilder.build(calendarId);
          })
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(EventsResponse.class);
      if (response == null) return out;
      if (response.items != null) {
        for (EventItem item : response.items) {
          if (out.size() == limit) break;
          out.add(toEvent(item));
        }
      }
      pageToken = response.nextPageToken;
      if (out.size() >= limit || pageToken == null || pageToken.isBlank()) return out;
    }
    // Still more pages and fewer events than asked for: an incomplete list must not pass for a
    // whole one, so fail loudly and let the caller say it could not read the calendar.
    throw new IllegalStateException("calendar read incomplete after " + MAX_PAGES + " pages");
  }

  @Override
  public Optional<CalendarEvent> getEvent(String accessToken, String calendarId, String eventId) {
    try {
      EventItem item = client.get()
          .uri(EVENT_PATH, calendarId, eventId)
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(EventItem.class);
      // A deleted event still answers 200 with status "cancelled": it is not there for the owner.
      if (item == null || item.id == null || "cancelled".equals(item.status)) return Optional.empty();
      return Optional.of(toEvent(item));
    } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Gone ex) {
      return Optional.empty();
    }
  }

  @Override
  public CalendarEvent updateEvent(
      String accessToken, String calendarId, String eventId, EventPatch patch) {
    Map<String, Object> body = new LinkedHashMap<>();
    if (patch.title() != null) body.put("summary", patch.title());
    if (patch.start() != null) {
      body.put("start", Map.of("dateTime", patch.start() + ":00", "timeZone", patch.timeZone()));
    }
    if (patch.end() != null) {
      body.put("end", Map.of("dateTime", patch.end() + ":00", "timeZone", patch.timeZone()));
    }
    EventItem updated = client.patch()
        .uri(uriBuilder -> uriBuilder.path(EVENT_PATH)
            .queryParam("sendUpdates", "all")
            .build(calendarId, eventId))
        .header("Authorization", "Bearer " + accessToken)
        .body(body)
        .retrieve()
        .body(EventItem.class);
    return toEvent(updated);
  }

  @Override
  public void deleteEvent(String accessToken, String calendarId, String eventId) {
    client.delete()
        .uri(uriBuilder -> uriBuilder.path(EVENT_PATH)
            .queryParam("sendUpdates", "all")
            .build(calendarId, eventId))
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .toBodilessEntity();
  }

  private static CalendarEvent toEvent(EventItem item) {
    if (item == null) return new CalendarEvent(null, "(No title)", null, null, List.of());
    List<String> attendees = new ArrayList<>();
    if (item.attendees != null) {
      for (Attendee a : item.attendees) {
        if (a.email != null && !a.email.isBlank() && !Boolean.TRUE.equals(a.self)) {
          attendees.add(a.email);
        }
      }
    }
    return new CalendarEvent(
        item.id,
        item.summary == null || item.summary.isBlank() ? "(No title)" : item.summary,
        item.start == null ? null : firstNonNull(item.start.dateTime, item.start.date),
        item.end == null ? null : firstNonNull(item.end.dateTime, item.end.date),
        List.copyOf(attendees));
  }

  @Override
  public CalendarEvent createEvent(String accessToken, String calendarId, NewEvent event) {
    Map<String, Object> body = Map.of(
        "summary", event.title(),
        "start", Map.of(
            "dateTime", event.date() + "T" + event.startTime() + ":00",
            "timeZone", event.timeZone()),
        "end", Map.of(
            "dateTime", event.date() + "T" + event.endTime() + ":00",
            "timeZone", event.timeZone()));

    EventItem created = client.post()
        .uri(EVENTS_PATH, calendarId)
        .header("Authorization", "Bearer " + accessToken)
        .body(body)
        .retrieve()
        .body(EventItem.class);

    return new CalendarEvent(
        created == null ? null : created.id,
        created == null || created.summary == null ? "(No title)" : created.summary,
        created == null || created.start == null ? null : firstNonNull(created.start.dateTime, created.start.date),
        created == null || created.end == null ? null : firstNonNull(created.end.dateTime, created.end.date));
  }

  @Override
  public List<CalendarSummary> listCalendars(String accessToken) {
    CalendarListResponse response = client.get()
        .uri(CALENDAR_LIST_PATH)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(CalendarListResponse.class);

    if (response == null || response.items == null) return List.of();
    List<CalendarSummary> out = new ArrayList<>(response.items.size());
    for (CalendarListItem item : response.items) {
      if (item.id == null || item.id.isBlank()) continue;
      // summaryOverride is the owner's own rename of a calendar — the name they will look for.
      String name = firstNonNull(blankToNull(item.summaryOverride), blankToNull(item.summary));
      out.add(new CalendarSummary(
          item.id,
          name == null ? item.id : name,
          Boolean.TRUE.equals(item.primary),
          "owner".equals(item.accessRole) || "writer".equals(item.accessRole)));
    }
    return out;
  }

  private static String blankToNull(String s) {
    return s == null || s.isBlank() ? null : s;
  }

  private static String firstNonNull(String a, String b) {
    return a != null ? a : b;
  }

  record EventsResponse(List<EventItem> items, String nextPageToken) {}

  record EventItem(
      String id, String summary, String status, EventTime start, EventTime end,
      List<Attendee> attendees) {}

  record Attendee(String email, Boolean self) {}

  record EventTime(String dateTime, String date) {}

  record CalendarListResponse(List<CalendarListItem> items) {}

  record CalendarListItem(
      String id, String summary, String summaryOverride, Boolean primary, String accessRole) {}
}
