package com.expressai.application.port.in;

import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Lists the automations available to a bot: every catalog definition the bot is eligible for (i.e.
 *  whose required capability it holds), paired with whether that automation is currently enabled.
 *  Read-only — powers the Automations catalog in the dashboard.
 *
 *  <p>Also included are automations that opt in to being advertised while ineligible; those come
 *  back with {@code locked} set, so the catalog can show them behind a lock rather than hiding a
 *  feature we are trying to sell. */
public interface ListBotAutomationsUseCase {

  List<BotAutomationView> list(Command command);

  record Command(UserId requesterId, BotId botId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  /** An automation plus its current enabled state and config values for the bot. The
   *  {@code config} map is keyed by the definition's {@link AutomationDefinition#configSchema()}
   *  field keys; it is empty for automations without a generic schema.
   *
   *  <p>{@code locked} means the bot does not hold the required capability and this automation is
   *  only present because it advertises itself — the owner can look and ask, but not switch it on.
   *  A locked view is never {@code enabled}. */
  record BotAutomationView(
      AutomationDefinition definition, boolean enabled, Map<String, Object> config,
      boolean locked) {

    /** Back-compat for callers from before locking existed: an eligible, unlocked view. */
    public BotAutomationView(
        AutomationDefinition definition, boolean enabled, Map<String, Object> config) {
      this(definition, enabled, config, false);
    }

    public BotAutomationView {
      Objects.requireNonNull(definition, "definition");
      // A defensive, unmodifiable copy that tolerates null values (an unset field reads as null).
      config = Collections.unmodifiableMap(
          new LinkedHashMap<>(Objects.requireNonNull(config, "config")));
    }
  }
}
