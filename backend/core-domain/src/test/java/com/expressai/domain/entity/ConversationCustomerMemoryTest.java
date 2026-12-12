package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.domain.valuetype.CustomerMemory.Outcome;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ConversationCustomerMemoryTest {

  private static final Instant NOW = Instant.parse("2026-09-07T10:00:00Z");

  private static Conversation conv() {
    return Conversation.start(ConversationId.of("c-1"), BotId.of("b-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
  }

  @Test
  void startsWithNoMemory() {
    assertThat(conv().customerMemory()).isEmpty();
  }

  @Test
  void rememberFactStoresItAndBumpsUpdatedAt() {
    Conversation c = conv();

    CustomerMemory.Change change =
        c.rememberFact("delivery address", "Calle Alicante 18", NOW.plusSeconds(5));

    assertThat(change.outcome()).isEqualTo(Outcome.SAVED);
    assertThat(c.customerMemory().orElseThrow().valueOf("delivery address"))
        .contains("Calle Alicante 18");
    assertThat(c.updatedAt()).isEqualTo(NOW.plusSeconds(5));
  }

  @Test
  void forgettingTheLastFactLeavesNoMemoryAtAll() {
    Conversation c = conv();
    c.rememberFact("phone", "600", NOW.plusSeconds(1));

    CustomerMemory.Change change = c.rememberFact("phone", "", NOW.plusSeconds(2));

    assertThat(change.outcome()).isEqualTo(Outcome.FORGOTTEN);
    assertThat(c.customerMemory()).isEmpty();
  }

  @Test
  void forgettingAnUnknownFactDoesNotBumpUpdatedAt() {
    Conversation c = conv();

    CustomerMemory.Change change = c.rememberFact("phone", null, NOW.plusSeconds(9));

    assertThat(change.outcome()).isEqualTo(Outcome.NOTHING_TO_FORGET);
    assertThat(c.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void recordCompletedOrderKeepsTheMemory() {
    Conversation c = conv();
    c.rememberFact("delivery address", "Calle Alicante 18", NOW.plusSeconds(1));

    c.recordCompletedOrder(NOW.plusSeconds(10));

    assertThat(c.contextCheckpointAt()).contains(NOW.plusSeconds(10));
    assertThat(c.customerMemory().orElseThrow().valueOf("delivery address"))
        .contains("Calle Alicante 18");
  }

  @Test
  void resetAiContextClearsTheMemory() {
    Conversation c = conv();
    c.rememberFact("delivery address", "Calle Alicante 18", NOW.plusSeconds(1));

    c.resetAiContext(NOW.plusSeconds(10));

    assertThat(c.contextCheckpointAt()).contains(NOW.plusSeconds(10));
    assertThat(c.customerMemory()).isEmpty();
  }

  @Test
  void replaceCustomerMemoryDoesNotBumpUpdatedAtAndStoresNullWhenEmpty() {
    Conversation c = conv();
    c.appendUserMessage(MessageId.of("m1"), "hola", NOW.plusSeconds(1));
    CustomerMemory edited = CustomerMemory.EMPTY
        .remember("allergies", "nuts", NOW.plusSeconds(30)).memory();

    c.replaceCustomerMemory(edited);

    assertThat(c.customerMemory()).contains(edited);
    assertThat(c.updatedAt()).isEqualTo(NOW.plusSeconds(1));

    c.replaceCustomerMemory(CustomerMemory.EMPTY);
    assertThat(c.customerMemory()).isEmpty();

    c.replaceCustomerMemory(null);
    assertThat(c.customerMemory()).isEmpty();
  }

  @Test
  void rehydrationSetterRestoresWithoutTouchingUpdatedAt() {
    Conversation c = conv();
    CustomerMemory stored = CustomerMemory.EMPTY.remember("name", "Marta", NOW).memory();

    c.setCustomerMemory(stored);

    assertThat(c.customerMemory()).contains(stored);
    assertThat(c.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void promptSectionIsNullWhenNothingIsRemembered() {
    assertThat(conv().customerMemoryPromptSection()).isNull();
  }

  @Test
  void promptSectionRendersTheFacts() {
    Conversation c = conv();
    c.rememberFact("allergies", "nuts", NOW);

    String section = c.customerMemoryPromptSection();

    assertThat(section).startsWith("CUSTOMER MEMORY:").contains("\n- allergies: nuts");
  }
}
