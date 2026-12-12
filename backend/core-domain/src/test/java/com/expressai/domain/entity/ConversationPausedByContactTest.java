package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ConversationPausedByContactTest {

  private static final Instant NOW = Instant.parse("2026-09-09T10:00:00Z");

  private static Conversation conversation() {
    return Conversation.start(ConversationId.of("c-1"), BotId.of("b-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(60));
  }

  @Test
  void pauseForContactPausesAndFlags() {
    Conversation c = conversation();

    c.pauseForContact(NOW);

    assertThat(c.isBotPaused()).isTrue();
    assertThat(c.botPausedAt()).contains(NOW);
    assertThat(c.isPausedByContact()).isTrue();
    assertThat(c.updatedAt()).isEqualTo(NOW);
  }

  /** A thread already paused by a handoff keeps its original pause instant: the flag is
   *  added, the takeover's timestamp is not rewritten. */
  @Test
  void pauseForContactKeepsAnExistingPauseInstant() {
    Conversation c = conversation();
    c.pauseBot(NOW.minusSeconds(30));

    c.pauseForContact(NOW);

    assertThat(c.botPausedAt()).contains(NOW.minusSeconds(30));
    assertThat(c.isPausedByContact()).isTrue();
  }

  @Test
  void resumeClearsBothPauseAndFlag() {
    Conversation c = conversation();
    c.pauseForContact(NOW);

    c.resumeBot(NOW.plusSeconds(1));

    assertThat(c.isBotPaused()).isFalse();
    assertThat(c.isPausedByContact()).isFalse();
  }

  @Test
  void manualPauseNeverSetsTheFlag() {
    Conversation c = conversation();

    c.pauseBot(NOW);

    assertThat(c.isPausedByContact()).isFalse();
  }

  @Test
  void rehydrateSetterRestoresTheFlagWithoutTouchingUpdatedAt() {
    Conversation c = conversation();
    Instant before = c.updatedAt();

    c.setPausedByContact(true);

    assertThat(c.isPausedByContact()).isTrue();
    assertThat(c.updatedAt()).isEqualTo(before);
  }
}
