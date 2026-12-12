package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebhookPayloadsTest {

  private static final Instant NOW = Instant.parse("2026-09-07T10:00:00Z");

  private static Conversation conv() {
    return Conversation.start(ConversationId.of("c-1"), BotId.of("b-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
  }

  @Test
  void customerPayloadCarriesTheMemoryAsAKeyValueObject() {
    Conversation c = conv();
    c.rememberFact("delivery address", "Calle Alicante 18", NOW);
    c.rememberFact("allergies", "nuts", NOW);

    Map<String, Object> data = WebhookPayloads.customer(c);

    assertThat(data.get("memory")).isEqualTo(Map.of(
        "delivery address", "Calle Alicante 18", "allergies", "nuts"));
  }

  @Test
  void customerPayloadMemoryIsAnEmptyObjectWhenNothingIsRemembered() {
    assertThat(WebhookPayloads.customer(conv()).get("memory")).isEqualTo(Map.of());
  }
}
