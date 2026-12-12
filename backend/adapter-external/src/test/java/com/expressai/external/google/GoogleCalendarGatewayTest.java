package com.expressai.external.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.CalendarGateway.CalendarEvent;
import com.expressai.application.port.out.CalendarGateway.CalendarSummary;
import com.expressai.application.port.out.CalendarGateway.NewEvent;
import java.time.LocalDate;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class GoogleCalendarGatewayTest {

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private CalendarGateway gateway;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://calendar.googleapis.test/calendar/v3")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new GoogleCalendarGateway(client);
  }

  @Test
  void listEventsBoundsToWholeDayAndOrdersByStartTime() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer acc-1"))
        .andExpect(queryParam("singleEvents", "true"))
        .andExpect(queryParam("orderBy", "startTime"))
        .andExpect(queryParam("timeMin", Matchers.startsWith("2026-04-28T00:00:00")))
        .andExpect(queryParam("timeMax", Matchers.startsWith("2026-04-28T23:59:59")))
        .andRespond(withSuccess(
            "{\"items\":["
                + "{\"id\":\"e1\",\"summary\":\"Standup\",\"start\":{\"dateTime\":\"2026-04-28T09:00:00-03:00\"},\"end\":{\"dateTime\":\"2026-04-28T09:30:00-03:00\"}},"
                + "{\"id\":\"e2\",\"start\":{\"date\":\"2026-04-28\"},\"end\":{\"date\":\"2026-04-29\"}}"
                + "]}",
            MediaType.APPLICATION_JSON));

    List<CalendarEvent> events = gateway.listEvents("acc-1", "primary", LocalDate.parse("2026-04-28"));

    assertThat(events).hasSize(2);
    assertThat(events.get(0).id()).isEqualTo("e1");
    assertThat(events.get(0).title()).isEqualTo("Standup");
    assertThat(events.get(0).start()).isEqualTo("2026-04-28T09:00:00-03:00");
    assertThat(events.get(1).title()).isEqualTo("(No title)");
    assertThat(events.get(1).start()).isEqualTo("2026-04-28");
  }

  @Test
  void listEventsHandlesMissingItemsArrayAsEmpty() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThat(gateway.listEvents("acc-1", "primary", LocalDate.parse("2026-04-28"))).isEmpty();
  }

  @Test
  void createEventPostsSummaryAndStartEndDateTimesWithTimeZone() {
    server.expect(requestTo("https://calendar.googleapis.test/calendar/v3/calendars/primary/events"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer acc-2"))
        .andExpect(jsonPath("$.summary").value("Demo with Acme"))
        .andExpect(jsonPath("$.start.dateTime").value("2026-04-29T10:00:00"))
        .andExpect(jsonPath("$.start.timeZone").value("America/Sao_Paulo"))
        .andExpect(jsonPath("$.end.dateTime").value("2026-04-29T11:00:00"))
        .andExpect(jsonPath("$.end.timeZone").value("America/Sao_Paulo"))
        .andRespond(withSuccess(
            "{\"id\":\"e-new\",\"summary\":\"Demo with Acme\","
                + "\"start\":{\"dateTime\":\"2026-04-29T10:00:00-03:00\"},"
                + "\"end\":{\"dateTime\":\"2026-04-29T11:00:00-03:00\"}}",
            MediaType.APPLICATION_JSON));

    CalendarEvent created = gateway.createEvent(
        "acc-2", "primary",
        new NewEvent("Demo with Acme", LocalDate.parse("2026-04-29"), "10:00", "11:00", "America/Sao_Paulo"));

    assertThat(created.id()).isEqualTo("e-new");
    assertThat(created.title()).isEqualTo("Demo with Acme");
  }

  // ── calendar picker (2026-09-05) ──────────────────────────────────────────────────────────

  /** Calendar ids carry {@code @} (and {@code #} for the built-in ones), so the path segment must
   *  be encoded or Google answers 404 for a calendar that exists. */
  @Test
  void createEventOnAChosenCalendarEncodesTheIdInThePath() {
    server.expect(requestTo(
            "https://calendar.googleapis.test/calendar/v3/calendars/abc%40group.calendar.google.com/events"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer acc-3"))
        .andExpect(jsonPath("$.summary").value("Corte"))
        .andRespond(withSuccess(
            "{\"id\":\"e-cal\",\"summary\":\"Corte\","
                + "\"start\":{\"dateTime\":\"2026-09-10T10:00:00+02:00\"},"
                + "\"end\":{\"dateTime\":\"2026-09-10T11:00:00+02:00\"}}",
            MediaType.APPLICATION_JSON));

    CalendarEvent created = gateway.createEvent(
        "acc-3", "abc@group.calendar.google.com",
        new NewEvent("Corte", LocalDate.parse("2026-09-10"), "10:00", "11:00", "Europe/Madrid"));

    assertThat(created.id()).isEqualTo("e-cal");
  }

  @Test
  void listEventsOnAChosenCalendarEncodesTheIdInThePath() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/%23contacts%40group.v.calendar.google.com/events")))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess("{\"items\":[]}", MediaType.APPLICATION_JSON));

    assertThat(gateway.listEvents(
        "acc-1", "#contacts@group.v.calendar.google.com", LocalDate.parse("2026-04-28"))).isEmpty();
  }

  @Test
  void listCalendarsMapsAccessRoleToWritableAndFlagsPrimary() {
    server.expect(requestTo("https://calendar.googleapis.test/calendar/v3/users/me/calendarList"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer acc-4"))
        .andRespond(withSuccess(
            "{\"items\":["
                + "{\"id\":\"owner@example.com\",\"summary\":\"owner@example.com\",\"primary\":true,\"accessRole\":\"owner\"},"
                + "{\"id\":\"abc@group.calendar.google.com\",\"summary\":\"Reservas\",\"summaryOverride\":\"Reservas WhatsApp\",\"accessRole\":\"writer\"},"
                + "{\"id\":\"shared@group.calendar.google.com\",\"summary\":\"Equipo\",\"accessRole\":\"reader\"},"
                + "{\"id\":\"#holidays@group.v.calendar.google.com\",\"summary\":\"Festivos\",\"accessRole\":\"freeBusyReader\"}"
                + "]}",
            MediaType.APPLICATION_JSON));

    List<CalendarSummary> calendars = gateway.listCalendars("acc-4");

    assertThat(calendars).hasSize(4);
    assertThat(calendars.get(0)).isEqualTo(new CalendarSummary("owner@example.com", "owner@example.com", true, true));
    // The owner's own rename (summaryOverride) is the name they recognise in the picker.
    assertThat(calendars.get(1)).isEqualTo(new CalendarSummary("abc@group.calendar.google.com", "Reservas WhatsApp", false, true));
    assertThat(calendars.get(2).writable()).isFalse();
    assertThat(calendars.get(3).writable()).isFalse();
    assertThat(calendars.get(3).primary()).isFalse();
  }

  // ── owner calendar tools (assistant-connects-google) ──────────────────────────────────────

  @Test
  void listEventsInARangeAsksForSingleOrderedEventsWithTheCapAndMapsAttendees() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer acc-5"))
        .andExpect(queryParam("timeMin", "2027-03-15T08:00:00Z"))
        .andExpect(queryParam("timeMax", "2027-03-16T08:00:00Z"))
        .andExpect(queryParam("singleEvents", "true"))
        .andExpect(queryParam("orderBy", "startTime"))
        .andExpect(queryParam("maxResults", "51"))
        .andRespond(withSuccess(
            "{\"items\":["
                + "{\"id\":\"e1\",\"summary\":\"Dentist\","
                + "\"start\":{\"dateTime\":\"2027-03-15T10:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T11:00:00+01:00\"},"
                + "\"attendees\":[{\"email\":\"me@example.com\",\"self\":true},"
                + "{\"email\":\"ana@example.com\"}]}"
                + "]}",
            MediaType.APPLICATION_JSON));

    List<CalendarEvent> events = gateway.listEvents("acc-5", "primary",
        java.time.Instant.parse("2027-03-15T08:00:00Z"),
        java.time.Instant.parse("2027-03-16T08:00:00Z"), 51);

    assertThat(events).hasSize(1);
    assertThat(events.get(0).id()).isEqualTo("e1");
    assertThat(events.get(0).attendees()).containsExactly("ana@example.com");
  }

  @Test
  void aShortPageWithANextPageTokenIsFollowedSoNoEventIsMissed() {
    // Google may answer with an empty page and a token while events remain.
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andExpect(queryParam("maxResults", "51"))
        .andRespond(withSuccess("{\"items\":[],\"nextPageToken\":\"p2\"}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andExpect(queryParam("pageToken", "p2"))
        .andExpect(queryParam("maxResults", "51"))
        .andRespond(withSuccess(
            "{\"items\":[{\"id\":\"e1\",\"summary\":\"Dentist\","
                + "\"start\":{\"dateTime\":\"2027-03-15T10:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T11:00:00+01:00\"}}],"
                + "\"nextPageToken\":\"p3\"}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andExpect(queryParam("pageToken", "p3"))
        .andExpect(queryParam("maxResults", "50"))
        .andRespond(withSuccess(
            "{\"items\":[{\"id\":\"e2\",\"summary\":\"Supplier call\","
                + "\"start\":{\"dateTime\":\"2027-03-15T12:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T12:30:00+01:00\"}}]}",
            MediaType.APPLICATION_JSON));

    List<CalendarEvent> events = gateway.listEvents("acc-5", "primary",
        java.time.Instant.parse("2027-03-15T08:00:00Z"),
        java.time.Instant.parse("2027-03-16T08:00:00Z"), 51);

    assertThat(events).extracting(CalendarEvent::id).containsExactly("e1", "e2");
    server.verify();
  }

  @Test
  void pagingStopsOnceTheCapIsInHand() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andRespond(withSuccess(
            "{\"items\":[{\"id\":\"e1\",\"start\":{\"dateTime\":\"2027-03-15T10:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T11:00:00+01:00\"}},"
                + "{\"id\":\"e2\",\"start\":{\"dateTime\":\"2027-03-15T12:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T13:00:00+01:00\"}}],"
                + "\"nextPageToken\":\"more\"}",
            MediaType.APPLICATION_JSON));

    List<CalendarEvent> events = gateway.listEvents("acc-5", "primary",
        java.time.Instant.parse("2027-03-15T08:00:00Z"),
        java.time.Instant.parse("2027-03-16T08:00:00Z"), 2);

    assertThat(events).hasSize(2);
    server.verify();
  }

  @Test
  void endlessShortPagesFailInsteadOfPassingForACompleteList() {
    for (int i = 0; i < 10; i++) {
      server.expect(requestTo(Matchers.startsWith(
              "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
          .andRespond(withSuccess("{\"items\":[],\"nextPageToken\":\"again\"}",
              MediaType.APPLICATION_JSON));
    }

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> gateway.listEvents("acc-5",
            "primary", java.time.Instant.parse("2027-03-15T08:00:00Z"),
            java.time.Instant.parse("2027-03-16T08:00:00Z"), 51))
        .isInstanceOf(IllegalStateException.class);
    server.verify();
  }

  @Test
  void aRangeReadOverThirtyOneDaysOrBackwardsIsRefusedWithoutCallingGoogle() {
    java.time.Instant from = java.time.Instant.parse("2027-03-01T00:00:00Z");

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> gateway.listEvents(
            "acc-5", "primary", from, from.plus(java.time.Duration.ofDays(31).plusHours(3)), 50))
        .isInstanceOf(IllegalArgumentException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> gateway.listEvents("acc-5", "primary", from, from, 50))
        .isInstanceOf(IllegalArgumentException.class);
    server.verify();
  }

  @Test
  void aRangeReadOfExactlyThirtyOneDaysIsAllowed() {
    server.expect(requestTo(Matchers.startsWith(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events")))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
    java.time.Instant from = java.time.Instant.parse("2027-03-01T00:00:00Z");

    assertThat(gateway.listEvents(
        "acc-5", "primary", from, from.plus(java.time.Duration.ofDays(31)), 50)).isEmpty();
  }

  @Test
  void getEventReturnsTheEventAndEncodesBothIdsInThePath() {
    server.expect(requestTo(
            "https://calendar.googleapis.test/calendar/v3/calendars/abc%40group.calendar.google.com/events/ev1"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(
            "{\"id\":\"ev1\",\"summary\":\"Dentist\","
                + "\"start\":{\"dateTime\":\"2027-03-15T10:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-15T11:00:00+01:00\"}}",
            MediaType.APPLICATION_JSON));

    assertThat(gateway.getEvent("acc-5", "abc@group.calendar.google.com", "ev1"))
        .hasValueSatisfying(e -> assertThat(e.title()).isEqualTo("Dentist"));
  }

  @Test
  void getEventIsEmptyForAnUnknownOrAlreadyCancelledEvent() {
    server.expect(requestTo("https://calendar.googleapis.test/calendar/v3/calendars/primary/events/nope"))
        .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators
            .withStatus(org.springframework.http.HttpStatus.NOT_FOUND));
    server.expect(requestTo("https://calendar.googleapis.test/calendar/v3/calendars/primary/events/gone"))
        .andRespond(withSuccess(
            "{\"id\":\"gone\",\"status\":\"cancelled\"}", MediaType.APPLICATION_JSON));

    assertThat(gateway.getEvent("acc-5", "primary", "nope")).isEmpty();
    assertThat(gateway.getEvent("acc-5", "primary", "gone")).isEmpty();
  }

  @Test
  void updateEventPatchesOnlyTheSetFieldsAndNotifiesAttendees() {
    server.expect(requestTo(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events/ev1?sendUpdates=all"))
        .andExpect(method(HttpMethod.PATCH))
        .andExpect(header("Authorization", "Bearer acc-6"))
        .andExpect(jsonPath("$.summary").value("Dentist (moved)"))
        .andExpect(jsonPath("$.start.dateTime").value("2027-03-16T10:00:00"))
        .andExpect(jsonPath("$.start.timeZone").value("Europe/Madrid"))
        .andExpect(jsonPath("$.end.dateTime").value("2027-03-16T11:00:00"))
        .andRespond(withSuccess(
            "{\"id\":\"ev1\",\"summary\":\"Dentist (moved)\","
                + "\"start\":{\"dateTime\":\"2027-03-16T10:00:00+01:00\"},"
                + "\"end\":{\"dateTime\":\"2027-03-16T11:00:00+01:00\"}}",
            MediaType.APPLICATION_JSON));

    CalendarEvent updated = gateway.updateEvent("acc-6", "primary", "ev1",
        new CalendarGateway.EventPatch(
            "Dentist (moved)", "2027-03-16T10:00", "2027-03-16T11:00", "Europe/Madrid"));

    assertThat(updated.title()).isEqualTo("Dentist (moved)");
  }

  @Test
  void aTitleOnlyUpdateSendsNoTimes() {
    server.expect(requestTo(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events/ev1?sendUpdates=all"))
        .andExpect(method(HttpMethod.PATCH))
        .andExpect(jsonPath("$.summary").value("Renamed"))
        .andExpect(jsonPath("$.start").doesNotExist())
        .andExpect(jsonPath("$.end").doesNotExist())
        .andRespond(withSuccess("{\"id\":\"ev1\",\"summary\":\"Renamed\"}", MediaType.APPLICATION_JSON));

    gateway.updateEvent("acc-6", "primary", "ev1",
        new CalendarGateway.EventPatch("Renamed", null, null, null));
  }

  @Test
  void deleteEventNotifiesAttendees() {
    server.expect(requestTo(
            "https://calendar.googleapis.test/calendar/v3/calendars/primary/events/ev1?sendUpdates=all"))
        .andExpect(method(HttpMethod.DELETE))
        .andExpect(header("Authorization", "Bearer acc-7"))
        .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators
            .withNoContent());

    gateway.deleteEvent("acc-7", "primary", "ev1");

    server.verify();
  }

  @Test
  void listCalendarsHandlesMissingItemsArrayAsEmpty() {
    server.expect(requestTo("https://calendar.googleapis.test/calendar/v3/users/me/calendarList"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThat(gateway.listCalendars("acc-4")).isEmpty();
  }
}
