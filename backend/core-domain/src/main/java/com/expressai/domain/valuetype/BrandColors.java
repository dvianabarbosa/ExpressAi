package com.expressai.domain.valuetype;

import java.util.Locale;
import java.util.regex.Pattern;

/** The owner's brand palette for generated creatives: canvas, text, and one accent. Three knobs
 *  only — the artboards derive their other tones (surface, hairline, muted, text-on-accent) from
 *  these by luminance, so an owner cannot pick a combination whose derived tones are unreadable.
 *
 *  <p>Values are strict {@code #rrggbb}. They are substituted into CSS on the rendered artboard,
 *  so the shape check is an injection guard as much as a format one. */
public record BrandColors(String background, String text, String accent) {

  private static final Pattern HEX = Pattern.compile("#[0-9a-f]{6}");

  public BrandColors {
    background = normalise(background, "background");
    text = normalise(text, "text");
    accent = normalise(accent, "accent");
  }

  public static BrandColors of(String background, String text, String accent) {
    return new BrandColors(background, text, accent);
  }

  private static String normalise(String value, String field) {
    if (value == null) {
      throw new IllegalArgumentException("brand " + field + " colour must not be null");
    }
    String hex = value.trim().toLowerCase(Locale.ROOT);
    if (!HEX.matcher(hex).matches()) {
      throw new IllegalArgumentException(
          "brand " + field + " colour must be #rrggbb, got '" + value + "'");
    }
    return hex;
  }
}
