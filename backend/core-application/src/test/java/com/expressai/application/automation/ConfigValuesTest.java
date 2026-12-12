package com.expressai.application.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfigValuesTest {

  @Test
  void parses_an_iso_date() {
    assertThat(ConfigValues.date(Map.of("startDate", "2026-08-06"), "startDate"))
        .isEqualTo(LocalDate.of(2026, 8, 6));
  }

  @Test
  void treats_absent_null_and_blank_as_no_value() {
    Map<String, Object> withNull = new HashMap<>();
    withNull.put("startDate", null);
    assertThat(ConfigValues.date(Map.of(), "startDate")).isNull();
    assertThat(ConfigValues.date(withNull, "startDate")).isNull();
    assertThat(ConfigValues.date(Map.of("startDate", "   "), "startDate")).isNull();
  }

  @Test
  void rejects_a_malformed_date() {
    assertThatThrownBy(() -> ConfigValues.date(Map.of("startDate", "06/08/2026"), "startDate"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("startDate");
  }
}
