package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationDefinition;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Discovers every {@link Automation} bean and indexes it by definition key. This is the seam that
 *  makes automations open-closed: the listing and configuration services depend on the registry, so
 *  a new automation is added by registering a bean — no central list, shim or switch to edit.
 *  Ordering is deterministic (by category, then key) so the catalog is stable. */
@Component
public class AutomationRegistry {

  private final Map<String, Automation> byKey = new LinkedHashMap<>();

  public AutomationRegistry(List<Automation> automations) {
    Objects.requireNonNull(automations, "automations").stream()
        .sorted(Comparator
            .comparingInt((Automation a) -> a.definition().category().ordinal())
            .thenComparing(a -> a.definition().key()))
        .forEach(a -> byKey.put(a.definition().key(), a));
  }

  public List<Automation> all() {
    return List.copyOf(byKey.values());
  }

  public Optional<Automation> byKey(String key) {
    return Optional.ofNullable(byKey.get(key));
  }

  public List<AutomationDefinition> definitions() {
    return byKey.values().stream().map(Automation::definition).toList();
  }
}
