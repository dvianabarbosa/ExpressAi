package com.expressai.domain.valuetype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class MealPlannerSettingsTest {

  private static final Instant T0 = Instant.parse("2026-07-01T10:00:00Z");
  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

  private static MealPlannerSettings subscribed() {
    return new MealPlannerSettings(
        true, T0, "sin gluten", List.of("champiñones"), List.of("lentejas"), 2,
        "THURSDAY", "cenas ligeras", "SUNDAY", 18, null);
  }

  @Test
  void defaultsSendDayToSundayAndHourTo18() {
    MealPlannerSettings settings = new MealPlannerSettings(
        true, T0, null, null, null, null, null, null, null, null, null);

    assertThat(settings.sendDay()).isEqualTo("SUNDAY");
    assertThat(settings.sendHourLocal()).isEqualTo(18);
    assertThat(settings.dislikes()).isEmpty();
    assertThat(settings.favorites()).isEmpty();
  }

  @Test
  void normalizesBlanksCaseAndListEntries() {
    MealPlannerSettings settings = new MealPlannerSettings(
        true, T0, "  ", List.of(" champiñones ", "", "  "), null, null,
        "thursday", " ", "monday", null, null);

    assertThat(settings.dietaryRestrictions()).isNull();
    assertThat(settings.dislikes()).containsExactly("champiñones");
    assertThat(settings.noCookDay()).isEqualTo("THURSDAY");
    assertThat(settings.notes()).isNull();
    assertThat(settings.sendDay()).isEqualTo("MONDAY");
  }

  @Test
  void rejectsInvalidValues() {
    assertThatThrownBy(() -> new MealPlannerSettings(
        true, T0, null, null, null, null, "jueves", null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("noCookDay");
    assertThatThrownBy(() -> new MealPlannerSettings(
        true, T0, null, null, null, null, null, null, null, 24, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sendHourLocal");
    assertThatThrownBy(() -> new MealPlannerSettings(
        true, T0, null, null, null, 0, null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("servings");
    assertThatThrownBy(() -> new MealPlannerSettings(
        true, T0, null, java.util.Collections.nCopies(21, "x"), null, null,
        null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("dislikes");
  }

  @Test
  void dueAtFiresOnSendDayAtOrAfterHourOncePerDay() {
    MealPlannerSettings settings = subscribed(); // SUNDAY at 18

    ZonedDateTime sundayEvening = ZonedDateTime.of(2026, 7, 5, 18, 5, 0, 0, MADRID);
    assertThat(settings.dueAt(sundayEvening)).isTrue();
    // Before the send hour, or on another weekday: not due.
    assertThat(settings.dueAt(sundayEvening.withHour(17))).isFalse();
    assertThat(settings.dueAt(sundayEvening.minusDays(1))).isFalse();
    // Claimed today: not due again; claimed last week: due.
    assertThat(settings.markSent(LocalDate.of(2026, 7, 5)).dueAt(sundayEvening)).isFalse();
    assertThat(settings.markSent(LocalDate.of(2026, 6, 28)).dueAt(sundayEvening)).isTrue();
    // Opted out: never due.
    assertThat(settings.optedOut().dueAt(sundayEvening)).isFalse();
  }

  @Test
  void optedOutKeepsPreferencesAndBookkeeping() {
    MealPlannerSettings out = subscribed().markSent(LocalDate.of(2026, 7, 5)).optedOut();

    assertThat(out.enabled()).isFalse();
    assertThat(out.dietaryRestrictions()).isEqualTo("sin gluten");
    assertThat(out.noCookDay()).isEqualTo("THURSDAY");
    assertThat(out.lastSentDate()).isEqualTo(LocalDate.of(2026, 7, 5));
    assertThat(out.optedInAt()).isEqualTo(T0);
  }

  @Test
  void promptSummaryRendersSubscriptionForTheModel() {
    String summary = subscribed().promptSummary();

    assertThat(summary).contains("subscribed to the weekly meal plan");
    assertThat(summary).contains("sin gluten");
    assertThat(summary).contains("champiñones");
    assertThat(summary).contains("lentejas");
    assertThat(summary).contains("2 people");
    assertThat(summary).contains("THURSDAY");
    assertThat(summary).contains("SUNDAY");
    assertThat(summary).contains("18:00");
  }

  @Test
  void promptSummaryTellsTheModelNotToReofferAfterOptOut() {
    assertThat(subscribed().optedOut().promptSummary())
        .contains("opted OUT")
        .contains("Do not offer it again");
  }
}
