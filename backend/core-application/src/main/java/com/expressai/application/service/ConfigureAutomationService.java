package com.expressai.application.service;

import com.expressai.application.automation.AutomationRegistry;
import com.expressai.application.port.in.ConfigureAutomationUseCase;
import com.expressai.domain.entity.Bot;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Applies a generic, schema-driven config submission by delegating to the target automation. The
 *  per-automation knowledge (which fields, which use case) lives in the {@link
 *  com.expressai.application.automation.Automation} bean, so this service is a thin, stable
 *  dispatcher. */
@Service
public final class ConfigureAutomationService implements ConfigureAutomationUseCase {

  private final AutomationRegistry registry;

  public ConfigureAutomationService(AutomationRegistry registry) {
    this.registry = Objects.requireNonNull(registry, "registry");
  }

  @Override
  public Bot configure(Command command) {
    return registry.byKey(command.definitionKey())
        .orElseThrow(() -> new IllegalArgumentException(
            "unknown automation: " + command.definitionKey()))
        .apply(command.requesterId(), command.botId(), command.values());
  }
}
