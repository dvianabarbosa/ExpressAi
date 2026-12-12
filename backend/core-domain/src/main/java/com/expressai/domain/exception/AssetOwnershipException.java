package com.expressai.domain.exception;

import com.expressai.domain.id.BotAssetId;
import com.expressai.domain.id.UserId;

/**
 * Raised when a user attempts to access or mutate a bot asset (or one of its children, e.g. a
 * catalog item) that belongs to a different user's bot.
 */
public final class AssetOwnershipException extends RuntimeException {

  public AssetOwnershipException(BotAssetId assetId, UserId actualOwner, UserId attemptedBy) {
    super(
        "user " + attemptedBy + " is not the owner of bot asset " + assetId
            + " (owner: " + actualOwner + ")");
  }
}
