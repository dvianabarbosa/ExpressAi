package com.expressai.application.parking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpanishPlatesTest {

  @Test
  void currentFormatMatchesWithSeparators() {
    assertThat(SpanishPlates.find("1234BCD")).contains("1234BCD");
    assertThat(SpanishPlates.find("mi matrícula es 1234 bcd")).contains("1234BCD");
    assertThat(SpanishPlates.find("1234-BCD gracias")).contains("1234BCD");
  }

  @Test
  void currentFormatRejectsVowelsAndQ() {
    assertThat(SpanishPlates.find("1234 ABE")).isEmpty();
    assertThat(SpanishPlates.find("1234 BQD")).isEmpty();
  }

  @Test
  void oldProvincialFormatMatches() {
    assertThat(SpanishPlates.find("CS-1234-AB")).contains("CS1234AB");
    assertThat(SpanishPlates.find("m 5678 x")).contains("M5678X");
  }

  @Test
  void ordinaryMessagesDoNotFalsePositive() {
    assertThat(SpanishPlates.find("quiero aparcar 100 minutos")).isEmpty();
    assertThat(SpanishPlates.find("calle gobernador 10")).isEmpty();
    assertThat(SpanishPlates.find("¿cuánto cuesta una hora?")).isEmpty();
    assertThat(SpanishPlates.find("")).isEmpty();
    assertThat(SpanishPlates.find(null)).isEmpty();
  }

  @Test
  void oldFormatRequiresRealProvinceCode() {
    // "EN"/"EL" are ordinary words, not province codes — must not read as plates.
    assertThat(SpanishPlates.find("en 2024 no aparqué allí")).isEmpty();
    assertThat(SpanishPlates.find("el 1234 es mi portal")).isEmpty();
  }
}
