package com.expressai.application.automation;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** Coerces a generic config value map (JSON-typed: Boolean / Number / String) into the typed values
 *  an automation's {@code apply} needs. Range/format validation stays in the domain. */
public final class ConfigValues {

  private ConfigValues() {}

  public static boolean bool(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    if (raw instanceof Boolean b) {
      return b;
    }
    if (raw instanceof String s) {
      return Boolean.parseBoolean(s.trim());
    }
    return false;
  }

  public static Integer integer(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    if (raw == null) {
      return null;
    }
    if (raw instanceof Number n) {
      return n.intValue();
    }
    String text = raw.toString().trim();
    if (text.isEmpty()) {
      return null;
    }
    try {
      return Integer.valueOf(text);
    } catch (NumberFormatException ex) {
      throw new IllegalArgumentException(key + " must be a whole number");
    }
  }

  public static int requiredInteger(Map<String, Object> values, String key) {
    Integer value = integer(values, key);
    if (value == null) {
      throw new IllegalArgumentException(key + " is required");
    }
    return value;
  }

  public static String string(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    if (raw == null) {
      return null;
    }
    String text = raw.toString().trim();
    return text.isEmpty() ? null : text;
  }

  /** Coerces an ISO-8601 {@code yyyy-MM-dd} value. Null/blank reads as "unset" (null) so a
   *  disabled automation can be saved with its dates cleared. */
  public static LocalDate date(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    if (raw == null) {
      return null;
    }
    String text = raw.toString().trim();
    if (text.isEmpty()) {
      return null;
    }
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException ex) {
      throw new IllegalArgumentException(key + " must be a date in YYYY-MM-DD format");
    }
  }
}
