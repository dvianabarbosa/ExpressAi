package com.expressai.domain.id;

/** Identity of a per-bot asset row (CATALOG, DOCUMENT, etc.) in the {@code bot_assets} table. */
public record BotAssetId(String value) {

  public BotAssetId {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("bot asset id must not be blank");
    }
  }

  public static BotAssetId of(String value) {
    return new BotAssetId(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
