package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Generic, schema-driven configuration of an automation on a bot: the dashboard submits a map of
 *  values keyed by the definition's configSchema fields, and this dispatches to the right concrete
 *  configuration behaviour. Lets one endpoint + one form serve any automation that declares a
 *  schema, instead of bespoke wiring per automation. */
public interface ConfigureAutomationUseCase {

  Bot configure(Command command);

  record Command(UserId requesterId, BotId botId, String definitionKey, Map<String, Object> values) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      definitionKey = Objects.requireNonNull(definitionKey, "definitionKey");
      // Tolerates null values: clearing a field (e.g. hour when disabling) submits an explicit null.
      values = Collections.unmodifiableMap(
          new LinkedHashMap<>(Objects.requireNonNull(values, "values")));
    }
  }
}
