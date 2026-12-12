package com.expressai.application.spend;

/** USD prices for one model. Token prices are per million tokens; {@code unitUsd} is per unit of
 *  whatever {@link UsageRecord#units()} counts for that model (an image, an audio second, a call).
 *  A cache price left at zero falls back to the Anthropic multipliers on the input price. */
public record ModelPrice(
    double inputPerMTok,
    double outputPerMTok,
    double cacheReadPerMTok,
    double cacheWritePerMTok,
    double unitUsd) {

  static final double CACHE_READ_MULTIPLIER = 0.1;
  static final double CACHE_WRITE_MULTIPLIER = 1.25;

  public static ModelPrice perToken(double inputPerMTok, double outputPerMTok) {
    return new ModelPrice(inputPerMTok, outputPerMTok, 0, 0, 0);
  }

  public static ModelPrice perUnit(double unitUsd) {
    return new ModelPrice(0, 0, 0, 0, unitUsd);
  }

  double effectiveCacheRead() {
    return cacheReadPerMTok > 0 ? cacheReadPerMTok : inputPerMTok * CACHE_READ_MULTIPLIER;
  }

  double effectiveCacheWrite() {
    return cacheWritePerMTok > 0 ? cacheWritePerMTok : inputPerMTok * CACHE_WRITE_MULTIPLIER;
  }
}
