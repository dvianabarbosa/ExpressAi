package com.expressai.domain.valuetype;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Phone number in E.164 format: leading "+", country code starting 1-9, total 2–15 digits.
 *
 * <p>Pattern is identical to the MVP's Zod schema in {@code lib/validations.ts}.
 */
public final class E164Phone {

  private static final Pattern PATTERN = Pattern.compile("^\\+[1-9]\\d{1,14}$");

  private final String value;

  private E164Phone(String value) {
    this.value = value;
  }

  public static E164Phone of(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("phone must not be null");
    }
    if (!PATTERN.matcher(raw).matches()) {
      throw new IllegalArgumentException(
          "phone must be in E.164 format (e.g. +5511999999999): \"" + raw + "\"");
    }
    return new E164Phone(raw);
  }

  public String value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof E164Phone other)) return false;
    return value.equals(other.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
