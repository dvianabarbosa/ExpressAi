package com.expressai.application.service;

import com.expressai.application.port.in.DispatchPendingWebhookDeliveriesUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookDispatchGateway;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.application.service.support.WebhookSignatures;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Drains the webhook outbox. For each due delivery the attempt is CLAIMED — attempt count +
 * backed-off next-attempt persisted — BEFORE the HTTP call (same crash-safety rule as
 * {@link RunDueAnnouncementSchedulesService}): a crash mid-dispatch can at worst duplicate one
 * delivery, never loop it. Endpoint failures feed the per-endpoint circuit breaker
 * ({@link WebhookEndpoint#AUTO_DISABLE_THRESHOLD}).
 */
@Service
public final class DispatchPendingWebhookDeliveriesService
    implements DispatchPendingWebhookDeliveriesUseCase {

  private static final int BATCH_LIMIT = 50;

  private final WebhookDeliveryRepository deliveries;
  private final WebhookEndpointRepository endpoints;
  private final WebhookDispatchGateway gateway;
  private final Clock clock;

  public DispatchPendingWebhookDeliveriesService(
      WebhookDeliveryRepository deliveries, WebhookEndpointRepository endpoints,
      WebhookDispatchGateway gateway, Clock clock) {
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.endpoints = Objects.requireNonNull(endpoints, "endpoints");
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    int delivered = 0;
    int failed = 0;
    var due = deliveries.findDue(now, BATCH_LIMIT);
    for (WebhookDelivery delivery : due) {
      Optional<WebhookEndpoint> endpointOpt = endpoints.findById(delivery.endpointId());
      if (endpointOpt.isEmpty() || !endpointOpt.get().isEnabled()) {
        delivery.abandon("endpoint deleted or disabled");
        deliveries.save(delivery);
        failed++;
        continue;
      }
      if (dispatchOne(delivery, endpointOpt.get())) {
        delivered++;
      } else {
        failed++;
      }
    }
    return new Result(due.size(), delivered, failed);
  }

  private boolean dispatchOne(WebhookDelivery delivery, WebhookEndpoint endpoint) {
    Instant now = clock.now();
    // Claim before send: persist the bumped attempt + backoff first.
    delivery.claimAttempt(now);
    deliveries.save(delivery);

    long timestamp = now.getEpochSecond();
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("Content-Type", "application/json");
    headers.put("X-ExpressAi-Event", delivery.eventType().wireName());
    headers.put("X-ExpressAi-Delivery-Id", delivery.id().value());
    headers.put("X-ExpressAi-Timestamp", String.valueOf(timestamp));
    headers.put("X-ExpressAi-Signature",
        WebhookSignatures.sign(endpoint.signingSecret(), timestamp, delivery.payloadJson()));

    WebhookDispatchGateway.Result result =
        gateway.deliver(endpoint.url(), delivery.payloadJson(), headers);

    Instant after = clock.now();
    if (result.success()) {
      delivery.markDelivered(after, result.statusCode());
      endpoint.recordSuccess(after);
    } else {
      delivery.recordFailure(result.statusCode(), result.error());
      endpoint.recordFailure(after, result.error());
    }
    deliveries.save(delivery);
    endpoints.save(endpoint);
    return result.success();
  }
}
