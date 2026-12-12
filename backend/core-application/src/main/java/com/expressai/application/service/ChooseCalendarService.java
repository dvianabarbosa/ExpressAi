package com.expressai.application.service;

import com.expressai.application.port.in.ChooseCalendarUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.CalendarGateway.CalendarSummary;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class ChooseCalendarService implements ChooseCalendarUseCase {

  private final BotRepository bots;
  private final IntegrationRepository integrations;
  private final CalendarGateway calendar;
  private final GoogleAccessTokens tokens;

  public ChooseCalendarService(
      BotRepository bots,
      IntegrationRepository integrations,
      GoogleOAuthClient googleOAuthClient,
      CalendarGateway calendar,
      Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.integrations = Objects.requireNonNull(integrations, "integrations");
    this.calendar = Objects.requireNonNull(calendar, "calendar");
    this.tokens = new GoogleAccessTokens(integrations, googleOAuthClient, clock);
  }

  @Override
  public List<CalendarSummary> listWritableCalendars(UserId requesterId, BotId botId) {
    ownedBot(requesterId, botId);
    return writableCalendars(connectedCalendar(botId));
  }

  @Override
  public Integration chooseCalendar(UserId requesterId, BotId botId, String calendarId) {
    ownedBot(requesterId, botId);
    if (calendarId == null || calendarId.isBlank()) {
      throw new IllegalArgumentException("calendarId is required");
    }
    Integration integration = connectedCalendar(botId);
    CalendarSummary chosen = writableCalendars(integration).stream()
        .filter(c -> c.id().equals(calendarId.trim()))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException(
            "calendar is not on the connected account's writable list"));
    integration.chooseCalendar(chosen.id(), chosen.name());
    return integrations.save(integration);
  }

  private List<CalendarSummary> writableCalendars(Integration integration) {
    return calendar.listCalendars(tokens.accessToken(integration)).stream()
        .filter(CalendarSummary::writable)
        .toList();
  }

  /** "Not connected" is an owner mistake (the card is only shown while connected), so it maps
   *  to 400 like the other integration guards, not to a 409. */
  private Integration connectedCalendar(BotId botId) {
    return integrations.findByBotIdAndType(botId, IntegrationType.GOOGLE_CALENDAR)
        .filter(i -> i.isEnabled() && i.tokens().isPresent())
        .orElseThrow(() -> new IllegalArgumentException("Google Calendar is not connected"));
  }

  private Bot ownedBot(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    return bot;
  }
}
