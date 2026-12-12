package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.id.BotId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LinkCodeAttemptsTest {

  private static final Instant T0 = Instant.parse("2026-11-02T10:00:00Z");
  private static final BotId BOT = BotId.of("bot-1");
  private static final String SENDER = "34670111222";

  private final LinkCodeAttempts attempts = new LinkCodeAttempts();

  @Test
  void locksASenderAfterFiveMissesInsideTheWindow() {
    for (int i = 0; i < LinkCodeAttempts.MAX_MISSES - 1; i++) {
      attempts.recordMiss(BOT, SENDER, T0.plusSeconds(i));
    }
    assertThat(attempts.locked(BOT, SENDER, T0.plusSeconds(10))).isFalse();

    attempts.recordMiss(BOT, SENDER, T0.plusSeconds(10));

    assertThat(attempts.locked(BOT, SENDER, T0.plusSeconds(11))).isTrue();
  }

  @Test
  void unlocksOnceTheOldestMissAgesOut() {
    for (int i = 0; i < LinkCodeAttempts.MAX_MISSES; i++) {
      attempts.recordMiss(BOT, SENDER, T0.plusSeconds(i));
    }

    assertThat(attempts.locked(BOT, SENDER, T0.plus(LinkCodeAttempts.WINDOW))).isTrue();
    assertThat(attempts.locked(BOT, SENDER, T0.plus(LinkCodeAttempts.WINDOW).plusSeconds(1)))
        .isFalse();
  }

  @Test
  void countsEachBotAndEachSenderSeparately() {
    for (int i = 0; i < LinkCodeAttempts.MAX_MISSES; i++) {
      attempts.recordMiss(BOT, SENDER, T0);
    }

    assertThat(attempts.locked(BOT, SENDER, T0)).isTrue();
    assertThat(attempts.locked(BotId.of("bot-2"), SENDER, T0)).isFalse();
    assertThat(attempts.locked(BOT, "34670999888", T0)).isFalse();
  }
}
