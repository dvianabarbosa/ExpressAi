package com.expressai.domain.exception;

import com.expressai.domain.id.BotId;

/** The bot has no CATALOG asset; product management needs one attached first. */
public final class CatalogNotAttachedException extends RuntimeException {
  public CatalogNotAttachedException(BotId botId) {
    super("bot " + botId.value() + " has no catalog attached");
  }
}
