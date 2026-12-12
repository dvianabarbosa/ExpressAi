package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/**
 * Reverses a WhatsApp connection: unsubscribes our app from the bot's WABA on Meta's side and
 * clears the bot's number binding locally, moving it to {@code DISCONNECTED}. The bot keeps its
 * config, personality and conversation history so the owner can reconnect the same or a different
 * number later via Embedded Signup.
 *
 * <p>Idempotent: disconnecting a bot that is not currently connected is a no-op that returns the
 * bot unchanged. The Meta unsubscribe is best-effort — a Graph API failure is logged but does not
 * block the local unbind, so the owner is never stranded in a half-connected state.
 */
public interface DisconnectWhatsappNumberUseCase {

  Bot disconnect(Command command);

  record Command(UserId ownerId, BotId botId) {

    public Command {
      Objects.requireNonNull(ownerId, "ownerId");
      Objects.requireNonNull(botId, "botId");
    }
  }
}
