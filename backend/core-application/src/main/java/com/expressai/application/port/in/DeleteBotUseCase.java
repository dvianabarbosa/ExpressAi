package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Deletes a bot owned by the requester, cascading to its WhatsApp provider instance. */
public interface DeleteBotUseCase {

  void delete(Command command);

  record Command(UserId requesterId, BotId botId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
