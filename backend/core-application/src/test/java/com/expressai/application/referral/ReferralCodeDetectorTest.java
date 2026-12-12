package com.expressai.application.referral;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReferralCodeDetectorTest {

  @Test
  void detectsCodeFromDeepLinkText() {
    assertThat(ReferralCodeDetector.detect(
            "Hola Casa Ejemplo! Quiero mi descuento. Vengo invitado por MARTA742"))
        .contains("MARTA742");
  }

  @Test
  void detectsFeminineVerbAndNormalisesToUpperCase() {
    assertThat(ReferralCodeDetector.detect("vengo invitada por marta742")).contains("MARTA742");
  }

  @Test
  void returnsEmptyWhenNoCodePresent() {
    assertThat(ReferralCodeDetector.detect("Hola, quiero ver el menú")).isEmpty();
    assertThat(ReferralCodeDetector.detect("")).isEmpty();
    assertThat(ReferralCodeDetector.detect(null)).isEmpty();
  }

  @Test
  void ignoresTooShortTokens() {
    // "AB" is only 2 chars — below the 3-char minimum, so not a code.
    assertThat(ReferralCodeDetector.detect("invitado por AB")).isEmpty();
  }

  @Test
  void stopsAtPunctuationAfterCode() {
    assertThat(ReferralCodeDetector.detect("Vengo invitado por JUAN99, gracias")).contains("JUAN99");
  }
}
