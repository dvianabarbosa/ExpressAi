package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class E164PhoneTest {

  @ParameterizedTest
  @ValueSource(strings = {"+5511999999999", "+12025550123", "+447911123456"})
  void acceptsValidE164Numbers(String raw) {
    assertThat(E164Phone.of(raw).value()).isEqualTo(raw);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "5511999999999",          // missing +
      "+05511999999999",        // leading 0 in country code
      "+",                       // empty digits
      "+1",                      // too short (needs 2+ digits after country)
      "+1234567890123456",       // too long (>15 digits)
      "+55 11 99999 9999",       // spaces
      "+55-11-99999-9999",       // dashes
      "abc",
      "",
  })
  void rejectsInvalidNumbers(String bad) {
    assertThatThrownBy(() -> E164Phone.of(bad))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsNull() {
    assertThatThrownBy(() -> E164Phone.of(null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void valueObjectsAreEqualByValue() {
    assertThat(E164Phone.of("+5511999999999")).isEqualTo(E164Phone.of("+5511999999999"));
  }
}
