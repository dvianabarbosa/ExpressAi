package com.expressai.application.spend;

import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;

/** Turns a {@link UsageRecord} into micro-USD. Pure; the table comes from configuration
 *  ({@code expressai.spend.prices}). Cost is computed once, at record time, so changing a price
 *  never rewrites what past calls cost. */
public final class SpendPricing {

  private final Map<String, ModelPrice> prices;
  private final double webSearchUsd;

  public SpendPricing(Map<String, ModelPrice> prices, double webSearchUsd) {
    this.prices = Map.copyOf(Objects.requireNonNull(prices, "prices"));
    this.webSearchUsd = webSearchUsd;
  }

  /** Empty when the model has no price — the caller still records the tokens, at zero cost. */
  public OptionalLong costMicros(UsageRecord usage) {
    ModelPrice price = prices.get(usage.model());
    if (price == null) {
      return OptionalLong.empty();
    }
    // tokens × USD-per-million-tokens is already micro-USD.
    double micros = usage.inputTokens() * price.inputPerMTok()
        + usage.outputTokens() * price.outputPerMTok()
        + usage.cacheReadTokens() * price.effectiveCacheRead()
        + usage.cacheWriteTokens() * price.effectiveCacheWrite()
        + usage.units() * price.unitUsd() * 1_000_000d
        + usage.webSearches() * webSearchUsd * 1_000_000d;
    return OptionalLong.of(Math.round(micros));
  }
}
