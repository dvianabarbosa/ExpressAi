package com.expressai.application.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhoneMaskTest {

  @Test
  void keepsOnlyTheLastThreeDigits() {
    assertThat(PhoneMask.mask("+34611222333")).isEqualTo("+•••333").doesNotContain("34611");
    assertThat(PhoneMask.mask("34611222333")).isEqualTo("+•••333");
  }

  @Test
  void shortOrMissingValuesAreFullyHidden() {
    assertThat(PhoneMask.mask(null)).isEqualTo("***");
    assertThat(PhoneMask.mask("")).isEqualTo("***");
    assertThat(PhoneMask.mask("  ")).isEqualTo("***");
    assertThat(PhoneMask.mask("+12")).isEqualTo("***");
    assertThat(PhoneMask.mask("abc")).isEqualTo("***");
  }
}
