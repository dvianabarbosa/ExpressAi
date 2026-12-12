package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.valuetype.SurveySettings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Customer surveys over WhatsApp Flows. Generalist (any bot category) but gated by the SURVEYS
 *  capability. No generic config schema: the questions need a builder, so configuration lives in
 *  the dedicated Survey panel (which also owns publishing the flow on the bot's WABA). */
@Component
public final class SurveyAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.SURVEY,
      "Customer survey",
      "Sends an in-chat WhatsApp form when a customer types the trigger command; answers are"
          + " captured in the conversation and emailed to the notification address.",
      AutomationCategory.SURVEYS,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_SURVEYS),
      AutomationAvailability.CATALOG,
      AutomationTrigger.EVENT);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    List<SurveySettings> surveys = bot.surveys();
    // Read-only summary for the catalog card; editing happens in the dedicated panel.
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("surveyCount", surveys.size());
    config.put("publishedCount", surveys.stream().filter(s -> s.flowId() != null).count());
    boolean anyEnabled = surveys.stream().anyMatch(SurveySettings::enabled);
    return new AutomationState(anyEnabled, config);
  }
}
