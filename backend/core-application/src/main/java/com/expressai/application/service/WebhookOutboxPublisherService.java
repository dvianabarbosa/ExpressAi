package com.expressai.application.service;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.JsonCodec;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.application.port.out.WebhookEventPublisher;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookDeliveryId;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Enqueues one PENDING {@link WebhookDelivery} per subscribed endpoint (the outbox write). Never
 * throws: a webhook must not break the order/message flow that emitted it. When no endpoint
 * subscribes to the event this is a cheap no-op.
 */
@Service
public final class WebhookOutboxPublisherService implements WebhookEventPublisher {

  private static final System.Logger log =
      System.getLogger(WebhookOutboxPublisherService.class.getName());

  private final WebhookEndpointRepository endpoints;
  private final WebhookDeliveryRepository deliveries;
  private final JsonCodec json;
  private final IdGenerator ids;
  private final Clock clock;

  public WebhookOutboxPublisherService(
      WebhookEndpointRepository endpoints, WebhookDeliveryRepository deliveries, JsonCodec json,
      IdGenerator ids, Clock clock) {
    this.endpoints = Objects.requireNonNull(endpoints, "endpoints");
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.json = Objects.requireNonNull(json, "json");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void publish(BotId botId, WebhookEventType type, Map<String, Object> data) {
    try {
      List<WebhookEndpoint> subscribed = endpoints.findEnabledByBotIdAndEvent(botId, type);
      if (subscribed.isEmpty()) {
        return;
      }
      Instant now = clock.now();
      for (WebhookEndpoint endpoint : subscribed) {
        WebhookDeliveryId deliveryId = WebhookDeliveryId.of(ids.newId());
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("id", deliveryId.value());
        envelope.put("type", type.wireName());
        envelope.put("created_at", now.toString());
        envelope.put("bot_id", botId.value());
        envelope.put("data", data);
        deliveries.save(WebhookDelivery.pending(
            deliveryId, endpoint.id(), botId, type, json.toJson(envelope), now));
      }
    } catch (RuntimeException e) {
      log.log(Level.WARNING,
          "webhook emission failed bot=" + botId.value() + " event=" + type.wireName() + ": " + e);
    }
  }
}
