package com.expressai.application.referral;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Detects a referral code in inbound text coming from a deep link such as
 *  {@code https://wa.me/34XXXXXXXXX?text=...Vengo invitado por MARTA742}. Pure, dependency-free
 *  logic in the spirit of {@code BatchOrderQuantities} / {@code MarketingOptOutKeywords}.
 *
 *  <p>The phrase is matched case-insensitively ({@code invitado}/{@code invitada}); the code is
 *  3..32 letters/digits and is normalised to upper-case so it matches the owner-assigned code on
 *  the referrer's conversation regardless of how the customer typed it. */
public final class ReferralCodeDetector {

  private static final Pattern PATTERN =
      Pattern.compile("invitad[oa]\\s+por\\s+([A-Za-z0-9]{3,32})", Pattern.CASE_INSENSITIVE);

  private ReferralCodeDetector() {}

  public static Optional<String> detect(String text) {
    if (text == null || text.isBlank()) {
      return Optional.empty();
    }
    Matcher matcher = PATTERN.matcher(text);
    if (!matcher.find()) {
      return Optional.empty();
    }
    return Optional.of(matcher.group(1).toUpperCase(Locale.ROOT));
  }
}
