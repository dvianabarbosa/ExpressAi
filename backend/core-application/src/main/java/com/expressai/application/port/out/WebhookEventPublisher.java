package com.expressai.application.port.out;

import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import java.util.Map;

/**
 * Fans an event out to the bot's subscribed webhook endpoints (as durable outbox rows picked up
 * by the dispatcher). Implementations must never throw: emission is best-effort and must not
 * break the business flow that triggered it.
 */
public interface WebhookEventPublisher {

  void publish(BotId botId, WebhookEventType type, Map<String, Object> data);
}
