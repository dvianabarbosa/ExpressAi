package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ConversationKindTest {

  private static final Instant NOW = Instant.parse("2026-08-29T10:00:00Z");

  private static Conversation conv() {
    return Conversation.start(
        ConversationId.of("c-1"), BotId.of("b-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
  }

  @Test
  void defaultsToCustomer() {
    assertThat(conv().kind()).isEqualTo(ConversationKind.CUSTOMER);
    assertThat(conv().isOwnerAdmin()).isFalse();
  }

  @Test
  void markOwnerAdminIsStickyAndIdempotent() {
    Conversation c = conv();
    Instant before = c.updatedAt();
    c.markOwnerAdmin();
    c.markOwnerAdmin();
    assertThat(c.isOwnerAdmin()).isTrue();
    assertThat(c.updatedAt()).isEqualTo(before);
  }

  @Test
  void rehydrationSetterRestoresKind() {
    Conversation c = conv();
    c.setKind(ConversationKind.OWNER_ADMIN);
    assertThat(c.isOwnerAdmin()).isTrue();
  }

  @Test
  void fromStringDefaultsToCustomer() {
    assertThat(ConversationKind.fromString(null)).isEqualTo(ConversationKind.CUSTOMER);
    assertThat(ConversationKind.fromString("OWNER_ADMIN"))
        .isEqualTo(ConversationKind.OWNER_ADMIN);
  }
}
