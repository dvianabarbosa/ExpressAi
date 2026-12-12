package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Map;

/** SPI for one kind of automation: a self-contained, self-registering unit that bundles its
 *  definition, how to read its current state off a bot, and how to apply a generic config
 *  submission. Adding a new automation means adding one bean implementing this — the catalog,
 *  listing and configuration services discover it through {@link AutomationRegistry} and never need
 *  editing. (Behaviour hooks — tools/scheduled/event — will join this interface when the runtime
 *  migrates onto it; for now an automation owns definition + read + apply.) */
public interface Automation {

  AutomationDefinition definition();

  /** Current enabled state + config values for the bot, keyed by the definition's schema fields. */
  AutomationState read(Bot bot);

  /** Applies a generic, schema-driven config submission. Automations without a generic editor
   *  inherit this default, which rejects the attempt. */
  default Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    throw new IllegalArgumentException(
        "automation '" + definition().key() + "' is not configurable from the catalog yet");
  }
}
