package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ChooseCalendarUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.CalendarGateway.CalendarSummary;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChooseCalendarServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-05T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-owner");
  private static final BotId BOT_ID = BotId.of("b-1");

  private static final CalendarSummary PRIMARY =
      new CalendarSummary("owner@example.com", "owner@example.com", true, true);
  private static final CalendarSummary RESERVAS =
      new CalendarSummary("abc@group.calendar.google.com", "Reservas WhatsApp", false, true);
  private static final CalendarSummary READ_ONLY =
      new CalendarSummary("shared@group.calendar.google.com", "Equipo", false, false);

  @Mock private BotRepository bots;
  @Mock private IntegrationRepository integrations;
  @Mock private GoogleOAuthClient googleOAuthClient;
  @Mock private CalendarGateway calendar;
  @Mock private Clock clock;

  private ChooseCalendarUseCase service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new ChooseCalendarService(bots, integrations, googleOAuthClient, calendar, clock);
    bot = Bot.create(BOT_ID, OWNER, "Lola", "p", NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  private Integration connectedCalendar() {
    Integration cal = Integration.placeholder(
        IntegrationId.of("i-cal"), BOT_ID, IntegrationType.GOOGLE_CALENDAR);
    cal.connect(OAuthTokens.of("acc-1", "ref-1", NOW.plusSeconds(3600)));
    return cal;
  }

  @Test
  void listWritableCalendarsDropsTheOnesTheAccountCanOnlyRead() {
    when(clock.now()).thenReturn(NOW);
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(connectedCalendar()));
    when(calendar.listCalendars("acc-1")).thenReturn(List.of(PRIMARY, RESERVAS, READ_ONLY));

    assertThat(service.listWritableCalendars(OWNER, BOT_ID)).containsExactly(PRIMARY, RESERVAS);
  }

  @Test
  void listWritableCalendarsRefusesWhenGoogleCalendarIsNotConnected() {
    Integration placeholder = Integration.placeholder(
        IntegrationId.of("i-cal"), BOT_ID, IntegrationType.GOOGLE_CALENDAR);
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(placeholder));

    assertThatThrownBy(() -> service.listWritableCalendars(OWNER, BOT_ID))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not connected");
    verify(calendar, never()).listCalendars(any());
  }

  @Test
  void listWritableCalendarsRefusesWhenThereIsNoIntegrationRowAtAll() {
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.listWritableCalendars(OWNER, BOT_ID))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void onlyTheOwnerCanListOrChoose() {
    UserId stranger = UserId.of("u-stranger");

    assertThatThrownBy(() -> service.listWritableCalendars(stranger, BOT_ID))
        .isInstanceOf(BotOwnershipException.class);
    assertThatThrownBy(() -> service.chooseCalendar(stranger, BOT_ID, RESERVAS.id()))
        .isInstanceOf(BotOwnershipException.class);
    verify(integrations, never()).save(any());
  }

  @Test
  void chooseCalendarSavesTheIdAndTheNameGoogleReports() {
    when(clock.now()).thenReturn(NOW);
    Integration cal = connectedCalendar();
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(calendar.listCalendars("acc-1")).thenReturn(List.of(PRIMARY, RESERVAS, READ_ONLY));
    when(integrations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Integration saved = service.chooseCalendar(OWNER, BOT_ID, "abc@group.calendar.google.com");

    assertThat(saved.calendarId()).contains("abc@group.calendar.google.com");
    assertThat(saved.calendarName()).contains("Reservas WhatsApp");
    verify(integrations).save(cal);
  }

  /** The id is validated against a fresh list, never trusted from the client. */
  @Test
  void chooseCalendarRejectsAnIdTheAccountCannotWriteTo() {
    when(clock.now()).thenReturn(NOW);
    Integration cal = connectedCalendar();
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(calendar.listCalendars("acc-1")).thenReturn(List.of(PRIMARY, RESERVAS, READ_ONLY));

    assertThatThrownBy(() -> service.chooseCalendar(OWNER, BOT_ID, "shared@group.calendar.google.com"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.chooseCalendar(OWNER, BOT_ID, "nope@group.calendar.google.com"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(cal.calendarId()).isEmpty();
    verify(integrations, never()).save(any());
  }

  @Test
  void chooseCalendarRejectsABlankId() {
    assertThatThrownBy(() -> service.chooseCalendar(OWNER, BOT_ID, " "))
        .isInstanceOf(IllegalArgumentException.class);
    verify(calendar, never()).listCalendars(any());
  }

  @Test
  void chooseCalendarRefreshesAnExpiredTokenBeforeAskingGoogle() {
    when(clock.now()).thenReturn(NOW);
    Integration cal = Integration.placeholder(
        IntegrationId.of("i-cal"), BOT_ID, IntegrationType.GOOGLE_CALENDAR);
    cal.connect(OAuthTokens.of("acc-old", "ref-old", NOW.minusSeconds(5)));
    when(integrations.findByBotIdAndType(BOT_ID, IntegrationType.GOOGLE_CALENDAR))
        .thenReturn(Optional.of(cal));
    when(googleOAuthClient.refresh(any()))
        .thenReturn(OAuthTokens.of("acc-new", "ref-new", NOW.plusSeconds(3600)));
    when(calendar.listCalendars("acc-new")).thenReturn(List.of(PRIMARY, RESERVAS));
    when(integrations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Integration saved = service.chooseCalendar(OWNER, BOT_ID, RESERVAS.id());

    assertThat(saved.calendarId()).contains(RESERVAS.id());
    assertThat(saved.tokens().orElseThrow().accessToken()).isEqualTo("acc-new");
  }
}
