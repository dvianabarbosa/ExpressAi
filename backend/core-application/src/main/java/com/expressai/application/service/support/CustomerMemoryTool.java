package com.expressai.application.service.support;

import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.valuetype.CustomerMemory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The {@code remember_customer_fact} tool: parses the model's {@code facts} array, applies each
 *  pair to the conversation through {@link Conversation#rememberFact}, and words a deterministic
 *  result the model rephrases in the bot's voice. Shared by the WhatsApp and Instagram
 *  dispatchers (each has its own switch) and, as {@code remember_owner_fact} with
 *  {@link Audience#OWNER}, by the owner agent on its OWNER_ADMIN thread; the caller saves the
 *  conversation.
 *
 *  <p>The wording is the evidence: a forget of a key that was never stored says so explicitly,
 *  the same guardrail {@code set_reminder_preferences} uses against a negation the model latched
 *  onto, so the model cannot confirm a deletion that never happened. */
public final class CustomerMemoryTool {

  public static final String NAME = "remember_customer_fact";
  /** The owner agent's twin: same store on the OWNER_ADMIN thread, same body, owner wording. */
  public static final String OWNER_NAME = "remember_owner_fact";

  /** Who the model is talking to. Only the wording of the result changes: the result is the
   *  model's evidence, and "do NOT tell the customer" said to the owner agent reads as a rule
   *  about someone else. */
  public enum Audience {
    CUSTOMER("customer"), OWNER("owner");
    final String word;
    Audience(String word) { this.word = word; }
  }

  private static final String BAD_ARGS =
      "Error: 'facts' must be a non-empty array of {key, value}. Nothing was stored.";

  private CustomerMemoryTool() {}

  public static ToolResult apply(Conversation conversation, ToolCall tc, Instant now) {
    return apply(conversation, tc, now, Audience.CUSTOMER);
  }

  public static ToolResult apply(
      Conversation conversation, ToolCall tc, Instant now, Audience audience) {
    Object raw = tc.args() == null ? null : tc.args().get("facts");
    if (!(raw instanceof List<?> entries) || entries.isEmpty()) {
      return new ToolResult(tc.name(), BAD_ARGS);
    }
    for (Object entry : entries) {
      if (!(entry instanceof Map<?, ?>)) {
        return new ToolResult(tc.name(), BAD_ARGS);
      }
    }

    List<String> saved = new ArrayList<>();
    List<String> forgotten = new ArrayList<>();
    List<String> nothingToForget = new ArrayList<>();
    List<String> evicted = new ArrayList<>();
    List<String> truncated = new ArrayList<>();
    int ignored = 0;
    for (Object entry : entries) {
      Map<?, ?> fact = (Map<?, ?>) entry;
      Object keyRaw = fact.get("key");
      Object valueRaw = fact.get("value");
      String key = keyRaw == null ? null : keyRaw.toString();
      String value = valueRaw == null ? null : valueRaw.toString();
      CustomerMemory.Change change;
      try {
        change = conversation.rememberFact(key, value, now);
      } catch (IllegalArgumentException blankKey) {
        ignored++;
        continue;
      }
      switch (change.outcome()) {
        case SAVED -> {
          String stored = change.memory().valueOf(change.key()).orElse("");
          saved.add(change.key() + " = \"" + stored + "\"");
          if (change.truncated()) truncated.add(change.key());
          if (change.evictedKey() != null) evicted.add(change.evictedKey());
        }
        case FORGOTTEN -> forgotten.add(change.key());
        case NOTHING_TO_FORGET -> nothingToForget.add(change.key());
      }
    }

    StringBuilder sb = new StringBuilder();
    if (!saved.isEmpty()) {
      sb.append("Saved: ").append(String.join("; ", saved)).append('.');
    }
    if (!forgotten.isEmpty()) {
      append(sb, "Forgot: " + String.join(", ", forgotten) + ".");
    }
    for (String key : nothingToForget) {
      append(sb, "Nothing to forget: no fact \"" + key + "\" was stored — do NOT tell the "
          + audience.word + " it was deleted.");
    }
    for (String key : truncated) {
      append(sb, "The value for \"" + key + "\" was truncated to "
          + CustomerMemory.MAX_VALUE_LENGTH + " characters.");
    }
    for (String key : evicted) {
      append(sb, "Evicted the oldest fact \"" + key + "\" to stay within "
          + CustomerMemory.MAX_FACTS + ".");
    }
    if (ignored > 0) {
      append(sb, "Ignored " + ignored + (ignored == 1 ? " entry" : " entries")
          + " with an empty key.");
    }
    append(sb, "Tell the " + audience.word + " briefly what you now remember"
        + (audience == Audience.CUSTOMER ? ", in the bot's voice" : "")
        + "; claim nothing beyond this result.");
    return new ToolResult(tc.name(), sb.toString());
  }

  private static void append(StringBuilder sb, String sentence) {
    if (sb.length() > 0) sb.append(' ');
    sb.append(sentence);
  }
}
