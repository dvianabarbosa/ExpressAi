package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class VacationOutboundPolicyTest {

  private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

  private static Bot newBot() {
    return Bot.create(BotId.of("bot-1"), UserId.of("owner-1"), "Bot", "Personality", CREATED_AT);
  }

  @Test
  void suppresses_proactive_sends_inside_the_window() {
    Bot bot = newBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "Europe/Madrid", null,
        Instant.parse("2026-08-05T08:00:00Z"));

    assertThat(VacationOutboundPolicy.suppressed(bot, Instant.parse("2026-08-20T07:00:00Z")))
        .isTrue();
  }

  @Test
  void allows_proactive_sends_outside_the_window() {
    Bot bot = newBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "Europe/Madrid", null,
        Instant.parse("2026-08-05T08:00:00Z"));

    assertThat(VacationOutboundPolicy.suppressed(bot, Instant.parse("2026-09-01T07:00:00Z")))
        .isFalse();
  }

  @Test
  void allows_everything_when_vacation_is_off() {
    assertThat(VacationOutboundPolicy.suppressed(newBot(), Instant.now())).isFalse();
  }
}
