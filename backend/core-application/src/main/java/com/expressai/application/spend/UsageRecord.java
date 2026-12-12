package com.expressai.application.spend;

import com.expressai.domain.enums.PaidBy;
import java.util.Objects;

/** What one paid call consumed, as the provider reported it. {@code units} is the non-token
 *  quantity: images for an image model, audio seconds for speech models, calls for a per-call
 *  service. {@code paidBy} says whose key made the call; it defaults to the platform, and a
 *  gateway that used the owner's key sets it with {@link #paidBy(PaidBy)}. */
public record UsageRecord(
    SpendFeature feature,
    String provider,
    String model,
    long inputTokens,
    long outputTokens,
    long cacheReadTokens,
    long cacheWriteTokens,
    int webSearches,
    long units,
    PaidBy paidBy) {

  public UsageRecord {
    Objects.requireNonNull(feature, "feature");
    Objects.requireNonNull(provider, "provider");
    Objects.requireNonNull(model, "model");
    paidBy = paidBy == null ? PaidBy.PLATFORM : paidBy;
  }

  /** A record paid by the platform. */
  public UsageRecord(SpendFeature feature, String provider, String model, long inputTokens,
      long outputTokens, long cacheReadTokens, long cacheWriteTokens, int webSearches,
      long units) {
    this(feature, provider, model, inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens,
        webSearches, units, PaidBy.PLATFORM);
  }

  /** A token-billed call (Anthropic, Gemini text/vision). */
  public static UsageRecord tokens(SpendFeature feature, String provider, String model,
      long input, long output, long cacheRead, long cacheWrite, int webSearches) {
    return new UsageRecord(feature, provider, model, input, output, cacheRead, cacheWrite,
        webSearches, 0);
  }

  /** A unit-billed call (images, audio seconds, per-call services). */
  public static UsageRecord units(SpendFeature feature, String provider, String model,
      long units) {
    return new UsageRecord(feature, provider, model, 0, 0, 0, 0, 0, units);
  }

  /** The same usage, attributed to whoever paid for the key that made the call. */
  public UsageRecord paidBy(PaidBy who) {
    return new UsageRecord(feature, provider, model, inputTokens, outputTokens, cacheReadTokens,
        cacheWriteTokens, webSearches, units, who);
  }
}
