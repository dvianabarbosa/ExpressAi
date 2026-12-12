package com.expressai.application.port.in;

import com.expressai.application.port.out.CalendarGateway.CalendarSummary;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/**
 * Google Calendar picker per bot (2026-09-05): the owner points the bot at one calendar of the
 * connected account. No choice means the account's {@code primary} calendar — the fallback lives
 * in {@code CalendarGateway.calendarIdOf}, never here.
 */
public interface ChooseCalendarUseCase {

  /** The calendars the connected account can write to (accessRole owner or writer).
   *  @throws IllegalArgumentException when Google Calendar is not connected on this bot. */
  List<CalendarSummary> listWritableCalendars(UserId requesterId, BotId botId);

  /** Validates {@code calendarId} against a FRESH writable list (the client is never trusted),
   *  then records it with the name Google reports.
   *  @throws IllegalArgumentException when not connected or the id is not writable. */
  Integration chooseCalendar(UserId requesterId, BotId botId, String calendarId);
}
