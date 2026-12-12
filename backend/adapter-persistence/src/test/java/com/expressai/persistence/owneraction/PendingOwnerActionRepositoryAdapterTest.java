package com.expressai.persistence.owneraction;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PendingOwnerActionRepositoryAdapterTest {

  private static final Instant NOW = Instant.parse("2026-08-29T10:00:00Z");

  @Test
  void argsSurviveTheJsonRoundTrip() {
    PendingOwnerAction action = new PendingOwnerAction(
        ConversationId.of("c-1"), "send_email",
        Map.of("to", "a@b.com", "subject", "Ñandú \"quoted\"", "body", "line1\nline2"),
        "resumen", NOW.plusSeconds(600));

    PendingOwnerActionJpaEntity row = PendingOwnerActionRepositoryAdapter.toRow(action, NOW);
    PendingOwnerAction back = PendingOwnerActionRepositoryAdapter.toDomain(row);

    assertThat(back).isEqualTo(action);
  }
}
