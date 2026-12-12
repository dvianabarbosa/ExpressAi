package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EmailTest {

  @Test
  void acceptsAValidAddressAndExposesItVerbatim() {
    Email email = Email.of("user@example.com");

    assertThat(email.value()).isEqualTo("user@example.com");
  }

  @Test
  void normalizesToLowercaseAndTrimsSurroundingWhitespace() {
    Email email = Email.of("  USER@Example.COM  ");

    assertThat(email.value()).isEqualTo("user@example.com");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "no-at-sign", "missing@tld", "@nope.com", "spaces in@addr.com"})
  void rejectsMalformedAddresses(String bad) {
    assertThatThrownBy(() -> Email.of(bad))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("email");
  }

  @Test
  void rejectsNull() {
    assertThatThrownBy(() -> Email.of(null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void valueObjectsAreEqualByValue() {
    assertThat(Email.of("a@b.com")).isEqualTo(Email.of("A@B.com"));
  }
}
