package com.expressai.external.ai;

import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import java.util.Map;

/** Reads the Messages API {@code usage} object into a {@link UsageRecord}. Kept as a raw map so a
 *  field Anthropic adds later cannot break deserialisation of the reply it rides on. */
final class AnthropicUsage {

  static final String PROVIDER = "anthropic";

  private AnthropicUsage() {}

  /** Null when the response carried no usage (never observed; a stub in a test). */
  static UsageRecord of(Map<String, Object> usage, SpendFeature feature, String model) {
    if (usage == null) {
      return null;
    }
    int webSearches = 0;
    if (usage.get("server_tool_use") instanceof Map<?, ?> serverTools) {
      webSearches = (int) number(serverTools.get("web_search_requests"));
    }
    return UsageRecord.tokens(feature, PROVIDER, model,
        number(usage.get("input_tokens")),
        number(usage.get("output_tokens")),
        number(usage.get("cache_read_input_tokens")),
        number(usage.get("cache_creation_input_tokens")),
        webSearches);
  }

  private static long number(Object value) {
    return value instanceof Number n ? n.longValue() : 0;
  }
}
