package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BrandColorsTest {

  @Test
  void accepts_six_digit_hex_and_normalises_to_lower_case() {
    BrandColors colors = BrandColors.of("#1A2B3C", "#FFFFFF", "#25d366");

    assertThat(colors.background()).isEqualTo("#1a2b3c");
    assertThat(colors.text()).isEqualTo("#ffffff");
    assertThat(colors.accent()).isEqualTo("#25d366");
  }

  @Test
  void rejects_anything_that_is_not_a_six_digit_hex_colour() {
    // These strings end up inside CSS on the rendered artboard: the strict shape is an
    // injection guard, not pedantry.
    assertThatThrownBy(() -> BrandColors.of("red", "#ffffff", "#25d366"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> BrandColors.of("#fff", "#ffffff", "#25d366"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> BrandColors.of("#12345g", "#ffffff", "#25d366"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> BrandColors.of("#123456;x", "#ffffff", "#25d366"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> BrandColors.of(null, "#ffffff", "#25d366"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
