package com.expressai.application.automation;

import com.expressai.application.port.in.ConfigureAppointmentRemindersUseCase;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Appointment booking + pre-appointment reminders. Generalist: the bot saves any dated customer
 *  event booked in chat (a food delivery, a doctor's visit, a reservation) and the scheduler
 *  texts the customer the configured number of hours before it. Gated by the APPOINTMENTS
 *  capability. Driven by the generic schema-based config form; the template params field is a
 *  comma-separated list because the generic form has no list widget yet. */
@Component
public final class AppointmentRemindersAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.APPOINTMENT_REMINDERS,
      "Appointment reminders",
      "Saves appointments and bookings your customers make in chat (a delivery, a visit, a"
          + " reservation) and automatically texts them a reminder before the appointment —"
          + " 24 hours ahead by default. Connect Google Calendar to also see each booking on"
          + " your own calendar.",
      AutomationCategory.ENGAGEMENT,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_APPOINTMENTS),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED,
      List.of(
          ConfigField.bool("enabled", "Enabled"),
          ConfigField.integer("leadHours", "Remind hours before", 1, 168)
              .withHelp("How many hours before the appointment the reminder is sent"
                  + " (default 24)."),
          ConfigField.template("templateName", "Reminder template")
              .withHelp("Approved WhatsApp template used to reach customers more than 24h after"
                  + " their last message — without one, only recently active customers get"
                  + " reminders."),
          ConfigField.string("templateLanguage", "Template language")
              .withHelp("The template's language code as approved by Meta, e.g. es or en."),
          ConfigField.string("templateParams", "Template variables")
              .withHelp("Comma-separated values for the template's {{1}}, {{2}}, … slots. Use"
                  + " {{name}} for the customer, {{summary}} for what was booked and {{when}} for"
                  + " when it is.")));

  private final ConfigureAppointmentRemindersUseCase configureAppointmentReminders;

  public AppointmentRemindersAutomation(
      ConfigureAppointmentRemindersUseCase configureAppointmentReminders) {
    this.configureAppointmentReminders =
        Objects.requireNonNull(configureAppointmentReminders, "configureAppointmentReminders");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", bot.appointmentRemindersEnabled());
    config.put("leadHours", bot.appointmentReminderLeadHoursConfigured().orElse(null));
    config.put("templateName", bot.appointmentTemplateName().orElse(null));
    config.put("templateLanguage", bot.appointmentTemplateLanguage().orElse(null));
    config.put("templateParams",
        bot.appointmentTemplateParams().isEmpty()
            ? null : String.join(", ", bot.appointmentTemplateParams()));
    return new AutomationState(bot.appointmentRemindersEnabled(), config);
  }

  @Override
  public Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    return configureAppointmentReminders.configure(
        new ConfigureAppointmentRemindersUseCase.Command(
            requester,
            botId,
            ConfigValues.bool(values, "enabled"),
            ConfigValues.integer(values, "leadHours"),
            ConfigValues.string(values, "templateName"),
            ConfigValues.string(values, "templateLanguage"),
            splitParams(ConfigValues.string(values, "templateParams"))));
  }

  private static List<String> splitParams(String csv) {
    if (csv == null || csv.isBlank()) {
      return List.of();
    }
    return Arrays.stream(csv.split(","))
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .toList();
  }
}
