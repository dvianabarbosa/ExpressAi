package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BotBatchPreorderTest {

  private static final Instant NOW = Instant.parse("2026-06-02T08:00:00Z");

  private Bot newBot() {
    return Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Casa Ejemplo", "friendly", NOW);
  }

  @Test
  void defaultsToDisabled() {
    Bot bot = newBot();
    assertThat(bot.batchPreorderEnabled()).isFalse();
    assertThat(bot.batchMinRations()).isEqualTo(10);
  }

  @Test
  void enableSetsMinimum() {
    Bot bot = newBot();
    Instant later = NOW.plusSeconds(60);

    bot.configureBatchPreorder(true, 8, later);

    assertThat(bot.batchPreorderEnabled()).isTrue();
    assertThat(bot.batchMinRations()).isEqualTo(8);
    assertThat(bot.updatedAt()).isEqualTo(later);
  }

  @Test
  void enableRejectsNonPositiveMinimum() {
    Bot bot = newBot();
    assertThatThrownBy(() -> bot.configureBatchPreorder(true, 0, NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("batchMinRations");
  }

  @Test
  void disablingKeepsMinimumValueButTurnsFeatureOff() {
    Bot bot = newBot();
    bot.configureBatchPreorder(true, 12, NOW);

    bot.configureBatchPreorder(false, null, NOW.plusSeconds(1));

    assertThat(bot.batchPreorderEnabled()).isFalse();
    // A null minimum while disabling leaves the last good value untouched.
    assertThat(bot.batchMinRations()).isEqualTo(12);
  }
}
