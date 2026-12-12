package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;

/** Owner switch: relay-only bots forward inbound WhatsApp to webhooks and never answer. */
public interface ConfigureInboundRelayUseCase {

  void setRelayOnly(UserId userId, BotId botId, boolean relayOnly);
}
