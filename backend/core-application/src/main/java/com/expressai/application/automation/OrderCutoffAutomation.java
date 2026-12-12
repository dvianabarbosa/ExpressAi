package com.expressai.application.automation;

import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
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

/** Stops accepting same-day orders after a configured time. Food/delivery only. First automation
 *  fully driven by the generic schema-based config form. */
@Component
public final class OrderCutoffAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.ORDER_CUTOFF,
      "Same-day order cutoff",
      "Stops accepting same-day orders after a configured time, rolling them to the next day.",
      AutomationCategory.OPERATIONS,
      BotCategory.FOOD,
      Optional.of(Bot.CAPABILITY_FOOD_ORDERING),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED,
      List.of(
          ConfigField.bool("enabled", "Enabled"),
          ConfigField.integer("hour", "Cutoff hour", 0, 23),
          ConfigField.integer("minute", "Cutoff minute", 0, 59),
          ConfigField.timezone("timezone", "Timezone")),
      // Cutoff/rollover rules ride the AI prompt on both channels.
      AutomationDefinition.ALL_CHANNELS);

  private final ConfigureOrderCutoffUseCase configureOrderCutoff;

  public OrderCutoffAutomation(ConfigureOrderCutoffUseCase configureOrderCutoff) {
    this.configureOrderCutoff = Objects.requireNonNull(configureOrderCutoff, "configureOrderCutoff");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", bot.orderCutoffEnabled());
    config.put("hour", bot.orderCutoffHour().orElse(null));
    config.put("minute", bot.orderCutoffMinute().orElse(null));
    config.put("timezone", bot.orderCutoffTimezone().orElse(null));
    return new AutomationState(bot.orderCutoffEnabled(), config);
  }

  @Override
  public Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    return configureOrderCutoff.configure(
        new ConfigureOrderCutoffUseCase.Command(
            requester,
            botId,
            ConfigValues.bool(values, "enabled"),
            ConfigValues.integer(values, "hour"),
            ConfigValues.integer(values, "minute"),
            ConfigValues.string(values, "timezone")));
  }
}
