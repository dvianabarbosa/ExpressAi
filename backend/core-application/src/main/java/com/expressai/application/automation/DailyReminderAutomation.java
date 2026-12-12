package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Proactive daily message on a schedule — the owner's instruction defines the content (a menu,
 *  a tip, an appointment nudge…), so the automation is domain-neutral. No generic config editor
 *  yet — its rich config (weekly values, templates) keeps its bespoke panel until a
 *  custom-component schema. */
@Component
public final class DailyReminderAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.DAILY_REMINDER,
      "Reminders",
      "Proactively messages subscribers on a schedule — recurring daily messages at the time each"
          + " customer picks, plus one-off reminders they request in chat.",
      AutomationCategory.ENGAGEMENT,
      BotCategory.GENERAL,
      Optional.empty(),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    return AutomationState.of(bot.dailyReminderEnabled());
  }
}
