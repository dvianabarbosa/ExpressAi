package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Enforces a weekly open/closed schedule and replies accordingly outside hours. Its per-day grid
 *  keeps its bespoke panel until a custom-component schema, so no generic editor yet. */
@Component
public final class OperatingHoursAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.OPERATING_HOURS,
      "Operating hours",
      "Enforces a weekly open/closed schedule and replies accordingly outside hours.",
      AutomationCategory.ENGAGEMENT,
      BotCategory.GENERAL,
      Optional.empty(),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED,
      // Pure AI-behaviour rule — applies wherever the assistant chats.
      AutomationDefinition.ALL_CHANNELS);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    return AutomationState.of(bot.operatingHoursEnabled());
  }
}
