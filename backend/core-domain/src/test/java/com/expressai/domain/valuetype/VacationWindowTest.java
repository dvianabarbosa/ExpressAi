package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class VacationWindowTest {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

  private static VacationWindow august() {
    return new VacationWindow(
        LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), MADRID,
        "Volvemos el 1 de septiembre");
  }

  @Test
  void covers_first_and_last_day_inclusive() {
    VacationWindow window = august();
    assertThat(window.isActiveOn(LocalDate.of(2026, 8, 6))).isTrue();
    assertThat(window.isActiveOn(LocalDate.of(2026, 8, 20))).isTrue();
    assertThat(window.isActiveOn(LocalDate.of(2026, 8, 31))).isTrue();
  }

  @Test
  void excludes_day_before_and_the_return_day() {
    VacationWindow window = august();
    assertThat(window.isActiveOn(LocalDate.of(2026, 8, 5))).isFalse();
    assertThat(window.isActiveOn(LocalDate.of(2026, 9, 1))).isFalse();
  }

  @Test
  void return_date_is_the_day_after_the_last_closed_day() {
    assertThat(august().returnDate()).isEqualTo(LocalDate.of(2026, 9, 1));
  }

  @Test
  void single_day_closure_is_allowed() {
    VacationWindow oneDay =
        new VacationWindow(LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 6), MADRID, null);
    assertThat(oneDay.isActiveOn(LocalDate.of(2026, 8, 6))).isTrue();
    assertThat(oneDay.returnDate()).isEqualTo(LocalDate.of(2026, 8, 7));
  }

  @Test
  void has_expired_only_after_the_last_closed_day() {
    VacationWindow window = august();
    assertThat(window.hasExpired(LocalDate.of(2026, 8, 31))).isFalse();
    assertThat(window.hasExpired(LocalDate.of(2026, 9, 1))).isTrue();
  }

  @Test
  void blank_note_is_normalised_to_null_and_text_is_trimmed() {
    assertThat(new VacationWindow(
            LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), MADRID, "   ").note())
        .isNull();
    assertThat(new VacationWindow(
            LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), MADRID, "  hola  ").note())
        .isEqualTo("hola");
  }

  @Test
  void rejects_end_before_start() {
    assertThatThrownBy(() -> new VacationWindow(
            LocalDate.of(2026, 8, 31), LocalDate.of(2026, 8, 6), MADRID, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("end");
  }

  @Test
  void rejects_null_start_end_or_zone() {
    assertThatThrownBy(() -> new VacationWindow(null, LocalDate.of(2026, 8, 31), MADRID, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new VacationWindow(LocalDate.of(2026, 8, 6), null, MADRID, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new VacationWindow(
            LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), null, null))
        .isInstanceOf(NullPointerException.class);
  }
}
