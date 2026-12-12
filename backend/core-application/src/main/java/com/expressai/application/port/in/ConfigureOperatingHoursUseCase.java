package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import java.time.DayOfWeek;
import java.util.Map;
import java.util.Objects;

/** Owner-facing configuration for the bot's weekly operating schedule (open days/hours). Distinct
 *  from {@link UpdateBotSettingsUseCase} because that one clears all conversation history on save —
 *  irrelevant and destructive for a schedule tweak. Mirrors {@link ConfigureOrderCutoffUseCase}. */
public interface ConfigureOperatingHoursUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      String timezone,
      Map<DayOfWeek, DayHours> schedule) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
