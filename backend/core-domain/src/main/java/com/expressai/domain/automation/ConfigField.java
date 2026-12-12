package com.expressai.domain.automation;

import java.util.Objects;
import java.util.Optional;

/** One declared knob of an automation's configuration. A definition's list of these is its
 *  {@code configSchema} — enough for the dashboard to render a generic form (no bespoke UI per
 *  automation) and for the backend to validate/coerce the submitted values. */
public record ConfigField(
    String key,
    String label,
    ConfigFieldType type,
    boolean required,
    Optional<Integer> min,
    Optional<Integer> max,
    Optional<String> help) {

  public ConfigField {
    key = requireNonBlank(key, "key");
    label = requireNonBlank(label, "label");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(min, "min");
    Objects.requireNonNull(max, "max");
    Objects.requireNonNull(help, "help");
  }

  public static ConfigField bool(String key, String label) {
    return new ConfigField(
        key, label, ConfigFieldType.BOOLEAN, false, Optional.empty(), Optional.empty(),
        Optional.empty());
  }

  public static ConfigField integer(String key, String label, int min, int max) {
    return new ConfigField(
        key, label, ConfigFieldType.INTEGER, false, Optional.of(min), Optional.of(max),
        Optional.empty());
  }

  /** An integer field with a lower bound but no upper bound (e.g. an unbounded count). */
  public static ConfigField integer(String key, String label, int min) {
    return new ConfigField(
        key, label, ConfigFieldType.INTEGER, false, Optional.of(min), Optional.empty(),
        Optional.empty());
  }

  public static ConfigField string(String key, String label) {
    return new ConfigField(
        key, label, ConfigFieldType.STRING, false, Optional.empty(), Optional.empty(),
        Optional.empty());
  }

  public static ConfigField timezone(String key, String label) {
    return new ConfigField(
        key, label, ConfigFieldType.TIMEZONE, true, Optional.empty(), Optional.empty(),
        Optional.empty());
  }

  /** A field naming one of the bot's Meta-approved WhatsApp templates (UI renders a picker). */
  public static ConfigField template(String key, String label) {
    return new ConfigField(
        key, label, ConfigFieldType.TEMPLATE, false, Optional.empty(), Optional.empty(),
        Optional.empty());
  }

  /** A calendar-day field (ISO-8601 {@code yyyy-MM-dd}); the UI renders a native date picker. */
  public static ConfigField date(String key, String label) {
    return new ConfigField(
        key, label, ConfigFieldType.DATE, false, Optional.empty(), Optional.empty(),
        Optional.empty());
  }

  /** A copy of this field carrying inline help text shown beneath the input. */
  public ConfigField withHelp(String help) {
    return new ConfigField(key, label, type, required, min, max, Optional.ofNullable(help));
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
