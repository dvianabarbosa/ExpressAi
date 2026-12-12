package com.expressai.domain.valuetype;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Owner-edited facts about the business a bot represents (V105). Every field is optional;
 *  blank is normalised to null so "" from a form clears a field. Validation lives here so the
 *  settings endpoint, the persistence read-back and any future owner-agent tool agree. */
public record BusinessProfile(
    String website,
    String description,
    String street,
    String city,
    String postalCode,
    String phone,
    String instagram,
    String mapsUrl) {

  public static final BusinessProfile EMPTY =
      new BusinessProfile(null, null, null, null, null, null, null, null);

  private static final Pattern INSTAGRAM_HANDLE = Pattern.compile("^[A-Za-z0-9._]{1,30}$");

  public BusinessProfile {
    website = url(website, "website");
    description = bounded(description, 500, "description");
    street = bounded(street, 200, "street");
    city = bounded(city, 120, "city");
    postalCode = bounded(postalCode, 20, "postalCode");
    phone = phone(phone);
    instagram = handle(instagram);
    mapsUrl = url(mapsUrl, "mapsUrl");
  }

  public boolean isEmpty() {
    return equals(EMPTY);
  }

  /** The website's hostname, lower-cased, for {@code web_search} allowed domains. */
  public Optional<String> websiteHost() {
    if (website == null) {
      return Optional.empty();
    }
    try {
      return Optional.ofNullable(new URI(website).getHost()).map(h -> h.toLowerCase(Locale.ROOT));
    } catch (URISyntaxException e) {
      return Optional.empty();
    }
  }

  private static String blankToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private static String bounded(String value, int max, String field) {
    String v = blankToNull(value);
    if (v != null && v.length() > max) {
      throw new IllegalArgumentException(field + " must be at most " + max + " characters");
    }
    return v;
  }

  private static String url(String value, String field) {
    String v = bounded(value, 500, field);
    if (v == null) {
      return null;
    }
    try {
      URI uri = new URI(v);
      String scheme = uri.getScheme();
      boolean http = scheme != null
          && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"));
      if (!http || uri.getHost() == null || uri.getHost().isBlank()) {
        throw new IllegalArgumentException(field + " must be an http(s) URL");
      }
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException(field + " must be an http(s) URL");
    }
    return v;
  }

  private static String phone(String value) {
    String v = blankToNull(value);
    return v == null ? null : E164Phone.of(v).value();
  }

  private static String handle(String value) {
    String v = blankToNull(value);
    if (v == null) {
      return null;
    }
    if (v.startsWith("@")) {
      v = v.substring(1);
    }
    if (!INSTAGRAM_HANDLE.matcher(v).matches()) {
      throw new IllegalArgumentException(
          "instagram must be a handle of 1-30 letters, digits, dots or underscores");
    }
    return v;
  }
}
