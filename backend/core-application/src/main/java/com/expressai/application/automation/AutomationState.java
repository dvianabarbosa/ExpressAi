package com.expressai.application.automation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** An automation's current state for a bot: whether it's enabled and its config values (keyed by
 *  the definition's schema fields; empty for automations without a generic schema). */
public record AutomationState(boolean enabled, Map<String, Object> config) {

  public AutomationState {
    // Null-tolerant unmodifiable copy: an unset config field reads as null.
    config = Collections.unmodifiableMap(
        new LinkedHashMap<>(Objects.requireNonNull(config, "config")));
  }

  /** State for an automation with no generic config schema. */
  public static AutomationState of(boolean enabled) {
    return new AutomationState(enabled, Map.of());
  }
}
