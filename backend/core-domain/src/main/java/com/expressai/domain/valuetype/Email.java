package com.expressai.domain.valuetype;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Email address value object. Normalized to lowercase and trimmed at construction.
 *
 * <p>Validation matches the loose pattern used across the MVP (Zod {@code z.string().email()})
 * — local-part + "@" + domain with at least one dot. Stricter RFC 5322 validation is intentionally
 * deferred; we accept what the upstream auth flow accepts.
 */
public final class Email {

  private static final Pattern PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

  private final String value;

  private Email(String value) {
    this.value = value;
  }

  public static Email of(String raw) {
    if (raw == null) {
      throw new IllegalArgumentException("email must not be null");
    }
    String normalized = raw.trim().toLowerCase();
    if (!PATTERN.matcher(normalized).matches()) {
      throw new IllegalArgumentException("invalid email: \"" + raw + "\"");
    }
    return new Email(normalized);
  }

  public String value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof Email other)) return false;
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
