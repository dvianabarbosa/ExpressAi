package com.expressai.domain.exception;

import com.expressai.domain.id.BotId;

public final class BotNotFoundException extends RuntimeException {

  private final BotId botId;

  public BotNotFoundException(BotId botId) {
    super("Bot not found: " + botId.value());
    this.botId = botId;
  }

  public BotId botId() {
    return botId;
  }
}
