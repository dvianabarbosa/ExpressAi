package com.expressai.domain.exception;

import com.expressai.domain.id.BotAssetId;

/** Raised when a {@link com.expressai.domain.entity.BotAsset} lookup misses. */
public final class BotAssetNotFoundException extends RuntimeException {

  public BotAssetNotFoundException(BotAssetId id) {
    super("bot asset not found: " + id);
  }
}
