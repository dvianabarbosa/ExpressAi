package com.expressai.application.port.out;

import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookEndpointId;
import java.util.List;
import java.util.Optional;

public interface WebhookEndpointRepository {

  Optional<WebhookEndpoint> findById(WebhookEndpointId id);

  List<WebhookEndpoint> findByBotId(BotId botId);

  /** Enabled endpoints on the bot whose subscription includes {@code event}. */
  List<WebhookEndpoint> findEnabledByBotIdAndEvent(BotId botId, WebhookEventType event);

  WebhookEndpoint save(WebhookEndpoint endpoint);

  void deleteById(WebhookEndpointId id);
}
