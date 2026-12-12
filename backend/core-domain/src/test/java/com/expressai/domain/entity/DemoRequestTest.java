package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DemoRequestTest {

  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  @Test
  void capturesNameEmailAndOptionalMessage() {
    DemoRequest req = DemoRequest.submit("d_1", "Alice", Email.of("alice@example.com"), "Interested!", NOW);

    assertThat(req.id()).isEqualTo("d_1");
    assertThat(req.name()).isEqualTo("Alice");
    assertThat(req.email().value()).isEqualTo("alice@example.com");
    assertThat(req.message()).contains("Interested!");
    assertThat(req.createdAt()).isEqualTo(NOW);
  }

  @Test
  void blankMessageIsTreatedAsAbsent() {
    DemoRequest req = DemoRequest.submit("d_1", "Alice", Email.of("a@b.com"), "  ", NOW);
    assertThat(req.message()).isEmpty();
  }

  @Test
  void rejectsBlankName() {
    assertThatThrownBy(() -> DemoRequest.submit("d_1", " ", Email.of("a@b.com"), null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
