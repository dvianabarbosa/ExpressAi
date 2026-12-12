package com.expressai.domain.instagram;

import java.util.List;
import java.util.Objects;

/** A platform-authored 1080x1350 artboard the model fills in. Code, not data — the same
 *  arrangement {@link com.expressai.domain.automation.AutomationDefinition} uses, and for the
 *  same reason: the layout is ours, only the copy is generated. */
public record InstagramTemplate(
    String key, String displayName, List<TemplateField> fields, List<String> palettes) {

  public InstagramTemplate {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(displayName, "displayName");
    fields = List.copyOf(Objects.requireNonNull(fields, "fields"));
    palettes = List.copyOf(Objects.requireNonNull(palettes, "palettes"));
    if (fields.isEmpty()) {
      throw new IllegalArgumentException("a template must declare at least one field");
    }
    if (palettes.isEmpty()) {
      throw new IllegalArgumentException("a template must declare at least one palette");
    }
  }

  public java.util.Optional<TemplateField> field(String name) {
    return fields.stream().filter(f -> f.name().equals(name)).findFirst();
  }
}
