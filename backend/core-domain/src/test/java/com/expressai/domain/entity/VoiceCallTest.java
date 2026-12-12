package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.VoiceCallId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class VoiceCallTest {

  private static final VoiceCallId ID = VoiceCallId.of("vc_1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONVERSATION_ID = ConversationId.of("conv-1");
  private static final String EXTERNAL_CALL_ID = "SCL_abc123";
  private static final Instant STARTED_AT = Instant.parse("2026-08-06T09:00:00Z");
  private static final Instant ENDED_AT = Instant.parse("2026-08-06T09:01:30Z");
  private static final Instant NOW = Instant.parse("2026-08-06T09:05:00Z");

  @Test
  void recordExposesAllFields() {
    VoiceCall call = VoiceCall.record(
        ID, BOT_ID, CONVERSATION_ID, EXTERNAL_CALL_ID, "INBOUND", "COMPLETED",
        STARTED_AT, ENDED_AT, 90, "hola", "summary", NOW);

    assertThat(call.id()).isEqualTo(ID);
    assertThat(call.botId()).isEqualTo(BOT_ID);
    assertThat(call.conversationId()).isEqualTo(CONVERSATION_ID);
    assertThat(call.externalCallId()).isEqualTo(EXTERNAL_CALL_ID);
    assertThat(call.direction()).isEqualTo("INBOUND");
    assertThat(call.outcome()).isEqualTo("COMPLETED");
    assertThat(call.startedAt()).isEqualTo(STARTED_AT);
    assertThat(call.endedAt()).contains(ENDED_AT);
    assertThat(call.durationSeconds()).isEqualTo(90);
    assertThat(call.transcript()).contains("hola");
    assertThat(call.summary()).contains("summary");
    assertThat(call.createdAt()).isEqualTo(NOW);
  }

  @Test
  void recordRejectsBlankExternalCallId() {
    assertThatThrownBy(() -> VoiceCall.record(
        ID, BOT_ID, CONVERSATION_ID, " ", "INBOUND", "COMPLETED",
        STARTED_AT, ENDED_AT, 90, "hola", "summary", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("externalCallId");
  }

  @Test
  void recordRejectsNegativeDuration() {
    assertThatThrownBy(() -> VoiceCall.record(
        ID, BOT_ID, CONVERSATION_ID, EXTERNAL_CALL_ID, "INBOUND", "COMPLETED",
        STARTED_AT, ENDED_AT, -1, "hola", "summary", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("durationSeconds");
  }

  @Test
  void recordRejectsAnEndedAtBeforeStartedAt() {
    // Untrusted external input (the telephony write-back) must not be able to assert a call that
    // ended before it started.
    Instant beforeStart = STARTED_AT.minusSeconds(1);

    assertThatThrownBy(() -> VoiceCall.record(
        ID, BOT_ID, CONVERSATION_ID, EXTERNAL_CALL_ID, "INBOUND", "COMPLETED",
        STARTED_AT, beforeStart, 90, "hola", "summary", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("endedAt");
  }

  @Test
  void recordAllowsANullEndedAt() {
    VoiceCall call = VoiceCall.record(
        ID, BOT_ID, CONVERSATION_ID, EXTERNAL_CALL_ID, "INBOUND", "NO_ANSWER",
        STARTED_AT, null, 0, "", null, NOW);

    assertThat(call.endedAt()).isEmpty();
  }
}
