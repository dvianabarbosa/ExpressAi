package com.expressai.domain.valuetype;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A customer's weekly meal-plan subscription (the MEAL_PLANNER automation), persisted as a JSONB
 * value on the conversation. The LLM captures the preferences conversationally via the
 * {@code save_meal_plan_preferences} tool; the platform then sends a personalised weekly plan on
 * {@link #sendDay} at {@link #sendHourLocal} (bot-local time).
 *
 * <p>{@link #noCookDay} is the weekday the customer has the least time to cook — the plan covers
 * that day with the business's own menu ("tu día Ejemplo"), which is the plan's single commercial slot.
 *
 * <p>Opting out flips {@link #enabled} but keeps the captured preferences, so re-enabling is
 * instant. {@code null} on the conversation means the customer never engaged with the planner.
 */
public record MealPlannerSettings(
    boolean enabled,
    Instant optedInAt,
    String dietaryRestrictions,
    List<String> dislikes,
    List<String> favorites,
    Integer servings,
    String noCookDay,
    String notes,
    String sendDay,
    Integer sendHourLocal,
    LocalDate lastSentDate) {

  /** Upper bound per preference list — bounds what a runaway tool call can grow the prompt to. */
  public static final int MAX_LIST_ITEMS = 20;

  public static final int DEFAULT_SEND_HOUR_LOCAL = 18;

  public MealPlannerSettings {
    dietaryRestrictions = blankToNull(dietaryRestrictions);
    dislikes = normalizeList(dislikes, "dislikes");
    favorites = normalizeList(favorites, "favorites");
    if (servings != null && servings < 1) {
      throw new IllegalArgumentException("servings must be at least 1");
    }
    noCookDay = normalizeDay(noCookDay, "noCookDay", null);
    notes = blankToNull(notes);
    sendDay = normalizeDay(sendDay, "sendDay", DayOfWeek.SUNDAY.name());
    if (sendHourLocal == null) {
      sendHourLocal = DEFAULT_SEND_HOUR_LOCAL;
    } else if (sendHourLocal < 0 || sendHourLocal > 23) {
      throw new IllegalArgumentException("sendHourLocal must be 0..23");
    }
  }

  /** True when the weekly plan should fire now: subscribed, it is the send day, the send hour has
   *  been reached, and nothing was sent yet this local day. Deliberately NOT named {@code isDue} —
   *  this record is persisted as JSON by Jackson, which would serialize an is-getter as a phantom
   *  property and then reject it on read (see {@link SurveySettings#ready()}). */
  public boolean dueAt(ZonedDateTime localNow) {
    return enabled
        && localNow.getDayOfWeek().name().equals(sendDay)
        && localNow.getHour() >= sendHourLocal
        && (lastSentDate == null || lastSentDate.isBefore(localNow.toLocalDate()));
  }

  /** Copy with the once-per-local-day claim guard stamped. Like announcement schedules, the
   *  sender persists this BEFORE the blast so a crash mid-send drops a week rather than
   *  double-sending. */
  public MealPlannerSettings markSent(LocalDate localDate) {
    return new MealPlannerSettings(enabled, optedInAt, dietaryRestrictions, dislikes, favorites,
        servings, noCookDay, notes, sendDay, sendHourLocal, localDate);
  }

  /** Copy with {@link #enabled} off. Preferences (and send bookkeeping) survive the opt-out. */
  public MealPlannerSettings optedOut() {
    return new MealPlannerSettings(false, optedInAt, dietaryRestrictions, dislikes, favorites,
        servings, noCookDay, notes, sendDay, sendHourLocal, lastSentDate);
  }

  /** Compact rendering of this subscription for the per-turn dynamic AI context. Covers the
   *  opted-out case too, so the model knows not to re-offer the planner to that customer. */
  public String promptSummary() {
    if (!enabled) {
      return "The customer previously opted OUT of the weekly meal plan. Do not offer it again "
          + "unless they bring it up themselves; their old preferences are kept, so re-enabling "
          + "is a single save_meal_plan_preferences call away.";
    }
    StringBuilder sb = new StringBuilder("The customer is subscribed to the weekly meal plan.");
    if (dietaryRestrictions != null) {
      sb.append(" Dietary restrictions: ").append(dietaryRestrictions).append('.');
    }
    if (!dislikes.isEmpty()) {
      sb.append(" Dislikes: ").append(String.join(", ", dislikes)).append('.');
    }
    if (!favorites.isEmpty()) {
      sb.append(" Favourites: ").append(String.join(", ", favorites)).append('.');
    }
    if (servings != null) {
      sb.append(" Cooks for ").append(servings).append(servings == 1 ? " person." : " people.");
    }
    if (noCookDay != null) {
      sb.append(" No-cook day (cover it with the business's menu): ").append(noCookDay).append('.');
    }
    if (notes != null) {
      sb.append(" Notes: ").append(notes).append('.');
    }
    sb.append(" The plan is sent every ").append(sendDay)
        .append(" around ").append(String.format(Locale.ROOT, "%02d:00", sendHourLocal))
        .append(" (bot-local time).");
    return sb.toString();
  }

  private static String blankToNull(String value) {
    return (value == null || value.isBlank()) ? null : value.trim();
  }

  private static List<String> normalizeList(List<String> values, String field) {
    if (values == null) {
      return List.of();
    }
    List<String> out = new ArrayList<>(values.size());
    for (String value : values) {
      String trimmed = value == null ? null : value.trim();
      if (trimmed != null && !trimmed.isEmpty()) {
        out.add(trimmed);
      }
    }
    if (out.size() > MAX_LIST_ITEMS) {
      throw new IllegalArgumentException(field + " allows at most " + MAX_LIST_ITEMS + " items");
    }
    return List.copyOf(out);
  }

  private static String normalizeDay(String value, String field, String fallback) {
    if (value == null || value.isBlank()) {
      return fallback;
    }
    try {
      return DayOfWeek.valueOf(value.trim().toUpperCase(Locale.ROOT)).name();
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException(field + " must be a weekday name MONDAY..SUNDAY");
    }
  }
}
