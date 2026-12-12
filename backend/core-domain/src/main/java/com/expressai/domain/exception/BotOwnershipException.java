package com.expressai.domain.exception;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Raised when a user attempts to access or mutate a bot they do not own. */
public final class BotOwnershipException extends RuntimeException {

  public BotOwnershipException(BotId botId, UserId actualOwner, UserId attemptedBy) {
    super(
        "user " + attemptedBy + " is not the owner of bot " + botId
            + " (owner: " + actualOwner + ")");
  }
}
