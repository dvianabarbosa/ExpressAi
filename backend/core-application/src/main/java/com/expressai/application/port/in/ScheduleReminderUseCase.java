package com.expressai.application.port.in;

import java.time.Instant;
import java.time.ZoneId;

/** Schedules a single-fire reminder for a conversation — the one place the rule set lives: the
 *  bot must have reminders enabled, {@code fireAtIso} is a local datetime resolved against the
 *  bot's reminder timezone (default UTC), an optional {@code menuDish} is resolved against the
 *  weekly menu rather than trusting the caller's own weekday→date arithmetic, and the resolved
 *  fire time must be in the future and no more than 30 days out.
 *
 *  <p>Both entry points that can promise a reminder call this: the {@code set_oneshot_reminder}
 *  chat tool ({@code IngestIncomingWhatsappMessageService}) and the voice agent's
 *  {@code POST /api/internal/voice/reminders}. Before this existed only the chat path had the
 *  logic — the voice agent promised reminders it had no way to keep, because the capability lived
 *  nowhere it could reach. See {@code ScheduleReminderService} for how the two callers share it
 *  without a second, drifting copy. */
public interface ScheduleReminderUseCase {

  Result schedule(Command command);

  record Command(String conversationId, String fireAtIso, String instruction, String menuDish) {}

  /** Sealed so every caller is forced to handle both branches explicitly rather than assuming
   *  success. */
  sealed interface Result permits Scheduled, Rejected {}

  /** @param zone the bot's reminder timezone {@code fireAtIso}/{@code menuDish} were resolved
   *              against — callers render the spoken/confirmed time in this zone, never UTC. */
  record Scheduled(String reminderId, Instant fireAt, ZoneId zone) implements Result {}

  /** @param detail extra context for the reason, currently only populated for
   *                {@link Reason#MENU_DISH_NOT_FOUND} (the dish name that wasn't found); {@code
   *                null} otherwise. */
  record Rejected(Reason reason, String detail) implements Result {}

  enum Reason {
    REMINDERS_DISABLED,
    MISSING_FIRE_AT,
    MISSING_INSTRUCTION,
    INVALID_FIRE_AT_FORMAT,
    MENU_DISH_NOT_FOUND,
    NOT_IN_FUTURE,
    TOO_FAR_OUT
  }
}
