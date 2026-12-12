package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.LocalDate;
import java.util.Objects;

/** Owner-facing configuration for a temporary closure. Separate from
 *  {@link UpdateBotSettingsUseCase} for the same reason as the order cutoff: that one wipes
 *  conversation history on save, which would be destructive for a schedule tweak. */
public interface ConfigureVacationModeUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      LocalDate startDate,
      LocalDate endDate,
      String timezone,
      String note) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
