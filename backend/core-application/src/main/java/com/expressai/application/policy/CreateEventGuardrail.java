package com.expressai.application.policy;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.domain.entity.Bot;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.regex.Pattern;

/** Pre-flight guardrail for outbound calendar event tool calls. Mirrors
 *  {@code lib/guardrails.ts} in the MVP. Date/time arguments are interpreted in
 *  the configured business timezone (e.g. {@code America/Sao_Paulo}).
 *
 *  <p>Not annotated with {@code @Component} because the constructor depends on a
 *  {@link ZoneId} that has no default Spring bean — see {@code CoreApplicationConfig}
 *  for the wiring. */
public class CreateEventGuardrail {

  static final String NAMESPACE = "create_event";
  static final int MAX_PER_DAY = 50;
  static final int MAX_DURATION_HOURS = 24;
  static final int MAX_FUTURE_YEARS = 2;

  private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
  private static final Pattern TIME_RE = Pattern.compile("^\\d{2}:\\d{2}$");

  private final RateLimitCounter counter;
  private final Clock clock;
  private final ZoneId zone;

  public CreateEventGuardrail(RateLimitCounter counter, Clock clock, ZoneId zone) {
    this.counter = Objects.requireNonNull(counter, "counter");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.zone = Objects.requireNonNull(zone, "zone");
  }

  public GuardrailResult validate(Bot bot, CreateEventArgs args) {
    String date = args.date() == null ? "" : args.date();
    String startTime = args.startTime() == null ? "" : args.startTime();
    String endTime = args.endTime() == null ? "" : args.endTime();

    if (!DATE_RE.matcher(date).matches()) {
      return GuardrailResult.deny("Invalid date format (expected YYYY-MM-DD)");
    }
    if (!TIME_RE.matcher(startTime).matches() || !TIME_RE.matcher(endTime).matches()) {
      return GuardrailResult.deny("Invalid time format (expected HH:MM)");
    }

    LocalDateTime start;
    LocalDateTime end;
    try {
      LocalDate localDate = LocalDate.parse(date);
      start = LocalDateTime.of(localDate, LocalTime.parse(startTime));
      end = LocalDateTime.of(localDate, LocalTime.parse(endTime));
    } catch (DateTimeParseException ex) {
      return GuardrailResult.deny("Could not parse date/time");
    }

    LocalDate today = clock.now().atZone(zone).toLocalDate();
    if (start.toLocalDate().isBefore(today)) {
      return GuardrailResult.deny("Cannot create events in the past");
    }
    if (start.toLocalDate().isAfter(today.plusYears(MAX_FUTURE_YEARS))) {
      return GuardrailResult.deny(
          "Cannot create events more than " + MAX_FUTURE_YEARS + " years in the future");
    }
    if (!end.isAfter(start)) {
      return GuardrailResult.deny("End time must be after start time");
    }
    if (Duration.between(start, end).toHours() > MAX_DURATION_HOURS) {
      return GuardrailResult.deny("Event duration exceeds " + MAX_DURATION_HOURS + "h");
    }

    String botId = bot.id().value();
    if (counter.peekToday(NAMESPACE, botId) >= MAX_PER_DAY) {
      return GuardrailResult.deny("Daily event limit reached (" + MAX_PER_DAY + "/day)");
    }

    counter.incrementToday(NAMESPACE, botId);
    return GuardrailResult.allow();
  }

  public record CreateEventArgs(String title, String date, String startTime, String endTime) {}
}
