package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.spend.SpendFeature;
import com.expressai.application.spend.UsageRecord;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AnthropicUsageTest {

  @Test
  void readsTokensCacheAndWebSearches() {
    Map<String, Object> usage = Map.of(
        "input_tokens", 1200,
        "output_tokens", 300,
        "cache_read_input_tokens", 5000,
        "cache_creation_input_tokens", 800,
        "server_tool_use", Map.of("web_search_requests", 2, "web_fetch_requests", 1));

    assertThat(AnthropicUsage.of(usage, SpendFeature.OWNER_AGENT, "claude-sonnet-5"))
        .isEqualTo(UsageRecord.tokens(SpendFeature.OWNER_AGENT, "anthropic", "claude-sonnet-5",
            1200, 300, 5000, 800, 2));
  }

  @Test
  void missingFieldsAreZeroAndMissingUsageIsNull() {
    assertThat(AnthropicUsage.of(Map.of("input_tokens", 10), SpendFeature.CHAT, "m"))
        .isEqualTo(UsageRecord.tokens(SpendFeature.CHAT, "anthropic", "m", 10, 0, 0, 0, 0));
    assertThat(AnthropicUsage.of(null, SpendFeature.CHAT, "m")).isNull();
  }
}
