package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Owner-facing configuration of the appointment-reminders automation: on/off, how many hours
 *  before the event the reminder fires (null → the 24h default), and the approved WhatsApp
 *  template used to reach customers outside the 24h session window. */
public interface ConfigureAppointmentRemindersUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      Integer leadHours,
      String templateName,
      String templateLanguage,
      List<String> templateParams) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
