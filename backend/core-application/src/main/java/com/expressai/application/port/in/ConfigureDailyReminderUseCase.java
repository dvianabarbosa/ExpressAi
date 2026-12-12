package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Owner-facing configuration for the bot's proactive daily reminder. Distinct from
 *  {@link UpdateBotSettingsUseCase} because that one clears all conversation history on save —
 *  irrelevant and destructive for a schedule tweak. */
public interface ConfigureDailyReminderUseCase {

  Bot configure(Command command);

  record Command(
      UserId requesterId,
      BotId botId,
      boolean enabled,
      String timezone,
      String instruction,
      String templateName,
      String templateLanguage,
      List<String> templateParams,
      String feedUrl,
      Map<DayOfWeek, String> weeklyValues,
      Map<LocalDate, String> dateOverrides,
      Map<DayOfWeek, Long> weeklyValuePrices,
      Map<LocalDate, Long> dateOverridePrices) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      templateParams = templateParams == null ? List.of() : List.copyOf(templateParams);
      weeklyValues = weeklyValues == null ? Map.of() : Map.copyOf(weeklyValues);
      dateOverrides = dateOverrides == null ? Map.of() : Map.copyOf(dateOverrides);
      weeklyValuePrices = weeklyValuePrices == null ? Map.of() : Map.copyOf(weeklyValuePrices);
      dateOverridePrices = dateOverridePrices == null ? Map.of() : Map.copyOf(dateOverridePrices);
    }
  }
}
