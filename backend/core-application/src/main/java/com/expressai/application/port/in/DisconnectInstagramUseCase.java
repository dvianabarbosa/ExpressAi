package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Unbinds a bot's Instagram account: clears the account id, handle and token so inbound
 *  Instagram webhooks stop resolving to the bot. The WhatsApp binding is untouched. */
public interface DisconnectInstagramUseCase {

  Bot disconnect(Command command);

  record Command(UserId requesterId, BotId botId) {}
}
