package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PendingOwnerActionTest {

  private static final Instant NOW = Instant.parse("2026-08-29T10:00:00Z");

  @Test
  void carriesToolArgsSummaryAndExpiry() {
    PendingOwnerAction action = new PendingOwnerAction(
        ConversationId.of("c-1"), "send_email",
        Map.of("to", "x@y.com", "subject", "Hola", "body", "..."),
        "Email a x@y.com — Hola", NOW.plusSeconds(600));
    assertThat(action.tool()).isEqualTo("send_email");
    assertThat(action.args()).containsEntry("to", "x@y.com");
  }

  @Test
  void argsAreDefensivelyCopied() {
    java.util.HashMap<String, String> args = new java.util.HashMap<>(Map.of("to", "x@y.com"));
    PendingOwnerAction action = new PendingOwnerAction(
        ConversationId.of("c-1"), "send_email", args, "s", NOW);
    args.put("to", "evil@z.com");
    assertThat(action.args()).containsEntry("to", "x@y.com");
    assertThatThrownBy(() -> action.args().put("k", "v"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void rejectsBlankTool() {
    assertThatThrownBy(() -> new PendingOwnerAction(
        ConversationId.of("c-1"), " ", Map.of(), "s", NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
