package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhoneNumbersTest {

  @Test
  void toE164OrNullPrefixesBareDigitsAndRejectsGarbage() {
    assertThat(PhoneNumbers.toE164OrNull("34600111222").value()).isEqualTo("+34600111222");
    assertThat(PhoneNumbers.toE164OrNull("+34 600 111 222").value()).isEqualTo("+34600111222");
    assertThat(PhoneNumbers.toE164OrNull("0034600111222")).isNull(); // leading zero: not E.164
    assertThat(PhoneNumbers.toE164OrNull("")).isNull();
    assertThat(PhoneNumbers.toE164OrNull(null)).isNull();
    assertThat(PhoneNumbers.toE164OrNull("1234567890123456")).isNull(); // 16 digits
  }
}
