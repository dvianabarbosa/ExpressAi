package com.expressai.application.port.out;

import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WebhookDeliveryRepository {

  Optional<WebhookDelivery> findById(WebhookDeliveryId id);

  /** PENDING deliveries whose {@code nextAttemptAt} is due, oldest first, capped at {@code limit}. */
  List<WebhookDelivery> findDue(Instant now, int limit);

  /** Most recent deliveries for one endpoint (dashboard status list), newest first. */
  List<WebhookDelivery> findRecentByEndpoint(WebhookEndpointId endpointId, int limit);

  WebhookDelivery save(WebhookDelivery delivery);
}
