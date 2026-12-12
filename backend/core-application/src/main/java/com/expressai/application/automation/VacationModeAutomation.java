package com.expressai.application.automation;

import com.expressai.application.port.in.ConfigureVacationModeUseCase;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.VacationWindow;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** A temporary closure with a date range. The assistant stays conversational — catalog questions
 *  and order details still work — but stops promising fulfilment before the return date and stops
 *  taking payment, and the bot's proactive sends go quiet for the duration.
 *
 *  <p>Ungated and {@link BotCategory#GENERAL}, like operating hours: every business takes a
 *  holiday, so a per-bot capability grant would be pure friction. Self-expiring — the window is
 *  compared against dates, so the day after {@code endDate} the bot is normal again with no cron
 *  and no owner action. */
@Component
public final class VacationModeAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.VACATION_MODE,
      "Vacation mode",
      "Pauses deliveries and payments for a date range; the bot explains and offers to follow up.",
      AutomationCategory.OPERATIONS,
      BotCategory.GENERAL,
      Optional.empty(),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED,
      List.of(
          ConfigField.bool("enabled", "Enabled"),
          ConfigField.date("startDate", "First closed day"),
          ConfigField.date("endDate", "Last closed day"),
          ConfigField.timezone("timezone", "Timezone")
              .withHelp("IANA id, e.g. Europe/Madrid. Leave blank to use the bot's existing "
                  + "timezone (opening hours, then order cutoff, then reminders)."),
          ConfigField.string("note", "Note to customers")),
      // Pure AI-behaviour + tool rule — applies wherever the assistant chats.
      AutomationDefinition.ALL_CHANNELS);

  private final ConfigureVacationModeUseCase configureVacationMode;

  public VacationModeAutomation(ConfigureVacationModeUseCase configureVacationMode) {
    this.configureVacationMode =
        Objects.requireNonNull(configureVacationMode, "configureVacationMode");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    Optional<VacationWindow> window = bot.vacation();
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", bot.vacationEnabled());
    config.put("startDate", window.map(w -> w.start().toString()).orElse(null));
    config.put("endDate", window.map(w -> w.end().toString()).orElse(null));
    config.put("timezone", window.map(w -> w.zone().getId()).orElse(null));
    config.put("note", window.map(VacationWindow::note).orElse(null));
    return new AutomationState(bot.vacationEnabled(), config);
  }

  @Override
  public Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    LocalDate start = ConfigValues.date(values, "startDate");
    LocalDate end = ConfigValues.date(values, "endDate");
    return configureVacationMode.configure(
        new ConfigureVacationModeUseCase.Command(
            requester,
            botId,
            ConfigValues.bool(values, "enabled"),
            start,
            end,
            ConfigValues.string(values, "timezone"),
            ConfigValues.string(values, "note")));
  }
}
