package com.expressai.application.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.policy.CreateEventGuardrail.CreateEventArgs;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CreateEventGuardrailTest {

  /** 2026-04-26 12:00 in São Paulo (UTC-3) → 2026-04-26T15:00:00Z */
  private static final Instant NOW = Instant.parse("2026-04-26T15:00:00Z");
  private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String NS = "create_event";

  @Mock private RateLimitCounter counter;
  @Mock private Clock clock;
  private CreateEventGuardrail guardrail;
  private Bot bot;

  @BeforeEach
  void setUp() {
    guardrail = new CreateEventGuardrail(counter, clock, ZONE);
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Bot", "Friendly", NOW);
  }

  @Test
  void allowsValidFutureEventUnderLimit() {
    when(clock.now()).thenReturn(NOW);
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "10:00", "11:00"));

    assertThat(result.allowed()).isTrue();
    verify(counter).incrementToday(NS, BOT_ID.value());
  }

  @Test
  void deniesInvalidDateFormat() {
    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "May 1", "10:00", "11:00"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("date format");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void deniesInvalidTimeFormat() {
    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "10am", "11am"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("time format");
  }

  @Test
  void deniesEventInThePast() {
    when(clock.now()).thenReturn(NOW);
    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-04-25", "10:00", "11:00"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("past");
  }

  @Test
  void allowsEventEarlierToday() {
    // "Today" in São Paulo, even if start time is before NOW (12:00 SP), should be allowed
    when(clock.now()).thenReturn(NOW);
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-04-26", "08:00", "09:00"));

    assertThat(result.allowed()).isTrue();
  }

  @Test
  void deniesEventMoreThan2YearsInTheFuture() {
    when(clock.now()).thenReturn(NOW);
    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2028-05-01", "10:00", "11:00"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("2 years");
  }

  @Test
  void deniesEndBeforeOrEqualStart() {
    when(clock.now()).thenReturn(NOW);
    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "10:00", "10:00"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("End time");
  }

  @Test
  void allowsNearFullDayDuration() {
    when(clock.now()).thenReturn(NOW);
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(0L);

    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "00:00", "23:59"));

    assertThat(result.allowed()).isTrue();
  }

  @Test
  void deniesWhenDailyLimitReached() {
    when(clock.now()).thenReturn(NOW);
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(50L);

    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "10:00", "11:00"));

    assertThat(result.allowed()).isFalse();
    assertThat(result.reason()).contains("Daily event limit");
    verify(counter, never()).incrementToday(eq(NS), eq(BOT_ID.value()));
  }

  @Test
  void allowsAtFortyNineAndDeniesAtFifty() {
    when(clock.now()).thenReturn(NOW);
    when(counter.peekToday(NS, BOT_ID.value())).thenReturn(49L);

    GuardrailResult result = guardrail.validate(
        bot, new CreateEventArgs("Meet", "2026-05-01", "10:00", "11:00"));

    assertThat(result.allowed()).isTrue();
    verify(counter).incrementToday(NS, BOT_ID.value());
  }
}
