package com.expressai.persistence.webhookdelivery;

import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
public class WebhookDeliveryRepositoryAdapter implements WebhookDeliveryRepository {

  private final JpaWebhookDeliveryRepository jpa;

  public WebhookDeliveryRepositoryAdapter(JpaWebhookDeliveryRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<WebhookDelivery> findById(WebhookDeliveryId id) {
    return jpa.findById(id.value()).map(WebhookDeliveryRepositoryAdapter::toDomain);
  }

  @Override
  public List<WebhookDelivery> findDue(Instant now, int limit) {
    return jpa.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
            WebhookDeliveryStatus.PENDING, now, PageRequest.of(0, limit)).stream()
        .map(WebhookDeliveryRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<WebhookDelivery> findRecentByEndpoint(WebhookEndpointId endpointId, int limit) {
    return jpa.findByEndpointIdOrderByCreatedAtDesc(endpointId.value(), PageRequest.of(0, limit))
        .stream()
        .map(WebhookDeliveryRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public WebhookDelivery save(WebhookDelivery delivery) {
    WebhookDeliveryJpaEntity row = jpa.findById(delivery.id().value())
        .orElseGet(() -> new WebhookDeliveryJpaEntity(
            delivery.id().value(), delivery.endpointId().value(), delivery.botId().value(),
            delivery.eventType(), delivery.payloadJson(), delivery.createdAt()));
    row.setStatus(delivery.status());
    row.setAttemptCount(delivery.attemptCount());
    row.setNextAttemptAt(delivery.nextAttemptAt());
    row.setLastAttemptAt(delivery.lastAttemptAt().orElse(null));
    row.setLastResponseCode(delivery.lastResponseCode().orElse(null));
    row.setLastError(delivery.lastError().orElse(null));
    row.setDeliveredAt(delivery.deliveredAt().orElse(null));
    jpa.save(row);
    return delivery;
  }

  private static WebhookDelivery toDomain(WebhookDeliveryJpaEntity row) {
    return WebhookDelivery.rehydrate(
        WebhookDeliveryId.of(row.getId()),
        WebhookEndpointId.of(row.getEndpointId()),
        BotId.of(row.getBotId()),
        row.getEventType(),
        row.getPayload(),
        row.getStatus(),
        row.getAttemptCount(),
        row.getNextAttemptAt(),
        row.getLastAttemptAt(),
        row.getLastResponseCode(),
        row.getLastError(),
        row.getCreatedAt(),
        row.getDeliveredAt());
  }
}
