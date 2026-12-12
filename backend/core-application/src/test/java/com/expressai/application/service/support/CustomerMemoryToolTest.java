package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CustomerMemoryToolTest {

  private static final Instant NOW = Instant.parse("2026-09-07T10:00:00Z");

  private static Conversation conv() {
    return Conversation.start(ConversationId.of("c-1"), BotId.of("b-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW);
  }

  private static ToolCall call(Object facts) {
    Map<String, Object> args = new HashMap<>();
    args.put("facts", facts);
    return new ToolCall(CustomerMemoryTool.NAME, args);
  }

  @Test
  void savesEveryFactAndListsThemInTheResult() {
    Conversation c = conv();

    ToolResult r = CustomerMemoryTool.apply(c, call(List.of(
        Map.of("key", "delivery address", "value", "Calle Alicante 18, 3B"),
        Map.of("key", "allergies", "value", "nuts"))), NOW);

    assertThat(r.name()).isEqualTo("remember_customer_fact");
    assertThat(r.result()).contains("Saved: delivery address = \"Calle Alicante 18, 3B\"; allergies = \"nuts\".");
    assertThat(c.customerMemory().orElseThrow().valueOf("allergies")).contains("nuts");
  }

  /** The owner agent shares the tool body; only the audience word and the closing line change,
   *  because the result is the model's evidence and it must not say "customer" to the owner. */
  @Test
  void ownerAudienceWordsTheResultForTheOwner() {
    Conversation c = conv();
    c.markOwnerAdmin();

    ToolResult r = CustomerMemoryTool.apply(c, new ToolCall("remember_owner_fact",
        Map.of("facts", List.of(
            Map.of("key", "supplier", "value", "Pescados Vte, delivers Tuesdays"),
            Map.of("key", "car", "value", "")))),
        NOW, CustomerMemoryTool.Audience.OWNER);

    assertThat(r.name()).isEqualTo("remember_owner_fact");
    assertThat(r.result()).contains("Saved: supplier = \"Pescados Vte, delivers Tuesdays\".");
    assertThat(r.result()).contains("Nothing to forget: no fact \"car\" was stored — do NOT tell the owner it was deleted.");
    assertThat(r.result()).contains("Tell the owner briefly what you now remember");
    assertThat(r.result()).doesNotContain("customer");
    assertThat(c.customerMemory().orElseThrow().valueOf("supplier")).contains("Pescados Vte, delivers Tuesdays");
  }

  @Test
  void emptyValueForgetsAndUnknownKeyIsRefusedAsNothingToForget() {
    Conversation c = conv();
    c.rememberFact("phone", "600", NOW);

    ToolResult r = CustomerMemoryTool.apply(c, call(List.of(
        Map.of("key", "phone", "value", ""),
        Map.of("key", "car"))), NOW.plusSeconds(1));

    assertThat(r.result()).contains("Forgot: phone.");
    assertThat(r.result()).contains("Nothing to forget: no fact \"car\" was stored — do NOT tell the customer it was deleted.");
    assertThat(c.customerMemory()).isEmpty();
  }

  @Test
  void reportsEvictionAndTruncation() {
    Conversation c = conv();
    for (int i = 0; i < CustomerMemory.MAX_FACTS; i++) {
      c.rememberFact("k" + i, "v", NOW.plusSeconds(i));
    }

    ToolResult r = CustomerMemoryTool.apply(c, call(List.of(
        Map.of("key", "notes", "value", "x".repeat(500)))), NOW.plusSeconds(100));

    assertThat(r.result()).contains("Evicted the oldest fact \"k0\" to stay within 20.");
    assertThat(r.result()).contains("truncated to 200 characters");
  }

  @Test
  void malformedArgsStoreNothing() {
    Conversation c = conv();

    assertThat(CustomerMemoryTool.apply(c, call(null), NOW).result())
        .startsWith("Error: 'facts' must be a non-empty array of {key, value}");
    assertThat(CustomerMemoryTool.apply(c, call(List.of()), NOW).result())
        .startsWith("Error: 'facts' must be a non-empty array of {key, value}");
    assertThat(CustomerMemoryTool.apply(c, call("not a list"), NOW).result())
        .startsWith("Error: 'facts' must be a non-empty array of {key, value}");
    assertThat(CustomerMemoryTool.apply(c, call(List.of("not an object")), NOW).result())
        .startsWith("Error: 'facts' must be a non-empty array of {key, value}");
    assertThat(CustomerMemoryTool.apply(c, new ToolCall(CustomerMemoryTool.NAME, null), NOW).result())
        .startsWith("Error: 'facts' must be a non-empty array of {key, value}");
    assertThat(c.customerMemory()).isEmpty();
  }

  @Test
  void blankKeyEntryIsSkippedAndReported() {
    Conversation c = conv();

    ToolResult r = CustomerMemoryTool.apply(c, call(List.of(
        Map.of("key", "  ", "value", "x"),
        Map.of("key", "name", "value", "Marta"))), NOW);

    assertThat(r.result()).contains("Ignored 1 entry with an empty key.");
    assertThat(r.result()).contains("Saved: name = \"Marta\".");
  }
}
