package com.expressai.application.automation;

import com.expressai.application.port.in.ConfigureOwnerAlertsUseCase;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Owner conversation alerts (spec 2026-09-01-owner-conversation-alerts): digests of customer
 *  activity on the owner's WhatsApp admin thread. Ungated and GENERAL — it only ever fires for
 *  a bot whose owner linked an admin phone, so a capability grant would be pure friction. */
@Component
public final class OwnerActivityAlertsAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.OWNER_ACTIVITY_ALERTS,
      "Customer activity alerts",
      "Tells you on WhatsApp when customers write to the bot, who they are (new or returning), "
          + "and when one needs a person. Needs WhatsApp admin access linked in Settings.",
      AutomationCategory.OPERATIONS,
      BotCategory.GENERAL,
      Optional.empty(),
      AutomationAvailability.CATALOG,
      AutomationTrigger.EVENT,
      List.of(
          ConfigField.bool("enabled", "Enabled"),
          ConfigField.string("scope", "What to alert about")
              .withHelp("ALL = every customer visit; NEW_ONLY = first-time customers only; "
                  + "HANDOFF_ONLY = only when the bot hands a chat to you.")),
      AutomationDefinition.WHATSAPP_ONLY);

  private final ConfigureOwnerAlertsUseCase configure;

  public OwnerActivityAlertsAutomation(ConfigureOwnerAlertsUseCase configure) {
    this.configure = Objects.requireNonNull(configure, "configure");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", bot.ownerAlertsEnabled());
    config.put("scope", bot.ownerAlertsScope().name());
    return new AutomationState(bot.ownerAlertsEnabled(), config);
  }

  @Override
  public Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    // A missing "enabled" key must mean "leave it alone", not false: ConfigValues.bool reads an
    // absent key as false, so a partial save of {"scope": …} would otherwise disable alerts.
    Boolean enabled = values.containsKey("enabled") ? ConfigValues.bool(values, "enabled") : null;
    return configure.configure(new ConfigureOwnerAlertsUseCase.Command(
        requester, botId, enabled, ConfigValues.string(values, "scope")));
  }
}
