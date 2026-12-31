package com.expressai.application.service.support;

import com.expressai.domain.valuetype.E164Phone;

/**
 * Phone-number normalisation shared by the Coexistence ingest paths.
 *
 * <p>Meta hands us the same number in two shapes: {@code display_phone_number} in the webhook
 * metadata is human-formatted ("+34 600 000 099"), while an echo's {@code to} and a history
 * thread's id arrive as bare digits ("34600000099"). Anything comparing one against the other has
 * to normalise both sides first.
 */
public final class PhoneNumbers {

  private PhoneNumbers() {}

  public static String masked(String digits) {
    return "••••" + digits.substring(Math.max(1, digits.length() - 3));
  }

  /** Digits only, so Meta's {@code display_phone_number} ("+34 600 000 099") compares equal to the
   *  bare digits an echo's {@code to} carries ("34600000099"). Null when nothing is left to
   *  compare, so a blank or punctuation-only value can never match another blank one. */
  public static String digitsOnly(String raw) {
    if (raw == null) {
      return null;
    }
    StringBuilder digits = new StringBuilder(raw.length());
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c >= '0' && c <= '9') {
        digits.append(c);
      }
    }
    return digits.isEmpty() ? null : digits.toString();
  }

  /** Meta's {@code state_sync[].contact.phone_number} and a whitelist entry as E.164, or null
   *  when the digits do not form one (empty, a leading zero, more than 15 digits). */
  public static E164Phone toE164OrNull(String raw) {
    String digits = digitsOnly(raw);
    if (digits == null) {
      return null;
    }
    try {
      return E164Phone.of("+" + digits);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }
}
