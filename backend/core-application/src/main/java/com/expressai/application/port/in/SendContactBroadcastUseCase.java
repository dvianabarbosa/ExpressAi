package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Owner-triggered, on-demand broadcast of the bot's configured (approved) template to ALL of its
 *  contacts, sent through the app's WhatsApp gateway — so each message is recorded in the
 *  conversation thread and delivery-tracked (sent/delivered/read), unlike an out-of-band Graph API
 *  blast. Works outside the 24h window because it's a template. */
public interface SendContactBroadcastUseCase {

  Result run(Command command);

  record Command(UserId requesterId, BotId botId) {
    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  /** @param totalContacts conversations considered; @param sent messages actually dispatched. */
  record Result(int totalContacts, int sent) {}
}
