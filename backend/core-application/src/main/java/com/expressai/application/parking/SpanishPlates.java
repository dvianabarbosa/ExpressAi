package com.expressai.application.parking;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds a Spanish vehicle registration (matrícula) in free text, tolerant of spaces/dashes
 *  ("1234 BCD", "1234-bcd"). Two formats:
 *
 *  <ul>
 *    <li>Current (since 2000): 4 digits + 3 consonants (vowels, Ñ and Q excluded by the DGT).</li>
 *    <li>Old provincial: 1-2 province letters + 4 digits + 1-2 letters (e.g. CS-1234-AB).</li>
 *  </ul>
 *
 *  Returns the normalized form (uppercase, no separators). Number-only or letter-only tokens
 *  never match, so ordinary sentences ("100 minutos", street numbers) can't false-positive. */
public final class SpanishPlates {

  private static final Pattern CURRENT = Pattern.compile("^[0-9]{4}[BCDFGHJKLMNPRSTVWXYZ]{3}$");
  private static final Pattern OLD = Pattern.compile("^([A-Z]{1,2})[0-9]{4}[A-Z]{1,2}$");

  /** Province codes ever issued on old-format plates. Requiring one kills false positives from
   *  ordinary words joined around a 4-digit number ("en 2024 no…" is not a plate). */
  private static final Set<String> PROVINCE_CODES = Set.of(
      "A", "AB", "AL", "AV", "B", "BA", "BI", "BU", "C", "CA", "CC", "CE", "CO", "CR", "CS",
      "CU", "GC", "GE", "GI", "GR", "GU", "H", "HU", "J", "L", "LE", "LO", "LU", "M", "MA",
      "ML", "MU", "NA", "O", "OR", "OU", "P", "PM", "PO", "S", "SA", "SE", "SG", "SO", "SS",
      "T", "TE", "TF", "TO", "V", "VA", "VI", "Z", "ZA");

  private SpanishPlates() {}

  /** The first plate-shaped candidate in the text, normalized; empty when none. */
  public static Optional<String> find(String text) {
    if (text == null || text.isBlank()) {
      return Optional.empty();
    }
    String[] tokens = text.toUpperCase(Locale.ROOT).split("[^A-Z0-9Ñ]+");
    // A plate may arrive split across up to 3 tokens ("1234 BCD", "CS 1234 AB") — try joined
    // windows of 1..3 consecutive tokens.
    for (int i = 0; i < tokens.length; i++) {
      StringBuilder joined = new StringBuilder();
      for (int j = i; j < Math.min(i + 3, tokens.length); j++) {
        if (tokens[j].isEmpty()) {
          break;
        }
        joined.append(tokens[j]);
        String candidate = joined.toString();
        if (candidate.length() > 8) {
          break;
        }
        if (CURRENT.matcher(candidate).matches()) {
          return Optional.of(candidate);
        }
        Matcher old = OLD.matcher(candidate);
        if (old.matches() && PROVINCE_CODES.contains(old.group(1))) {
          return Optional.of(candidate);
        }
      }
    }
    return Optional.empty();
  }
}
