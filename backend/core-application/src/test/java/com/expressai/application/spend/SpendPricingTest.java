package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class SpendPricingTest {

  private final SpendPricing pricing = new SpendPricing(Map.of(
      "claude-sonnet-5", ModelPrice.perToken(2, 10),
      "gemini-2.5-flash-image", ModelPrice.perUnit(0.039),
      "whisper-1", ModelPrice.perUnit(0.0001)), 0.01);

  @Test
  void tokensAtPerMillionPricesAreMicroUsd() {
    // 1M in × $2 + 100k out × $10 = $2 + $1
    UsageRecord usage = UsageRecord.tokens(SpendFeature.CHAT, "anthropic", "claude-sonnet-5",
        1_000_000, 100_000, 0, 0, 0);
    assertThat(pricing.costMicros(usage)).hasValue(3_000_000);
  }

  @Test
  void cacheFallsBackToAnthropicMultipliers() {
    // 1M cache read × $0.20 + 1M cache write × $2.50
    UsageRecord usage = UsageRecord.tokens(SpendFeature.CHAT, "anthropic", "claude-sonnet-5",
        0, 0, 1_000_000, 1_000_000, 0);
    assertThat(pricing.costMicros(usage)).hasValue(2_700_000);
  }

  @Test
  void webSearchesAreBilledPerSearch() {
    UsageRecord usage = UsageRecord.tokens(SpendFeature.OWNER_AGENT, "anthropic",
        "claude-sonnet-5", 0, 0, 0, 0, 3);
    assertThat(pricing.costMicros(usage)).hasValue(30_000);
  }

  @Test
  void unitsArePricedPerUnit() {
    assertThat(pricing.costMicros(UsageRecord.units(SpendFeature.IMAGE, "gemini",
        "gemini-2.5-flash-image", 2))).hasValue(78_000);
    assertThat(pricing.costMicros(UsageRecord.units(SpendFeature.TRANSCRIPTION, "openai",
        "whisper-1", 60))).hasValue(6_000);
  }

  @Test
  void unknownModelHasNoPrice() {
    assertThat(pricing.costMicros(UsageRecord.tokens(SpendFeature.CHAT, "anthropic",
        "claude-new-model", 10, 10, 0, 0, 0))).isEmpty();
  }
}
