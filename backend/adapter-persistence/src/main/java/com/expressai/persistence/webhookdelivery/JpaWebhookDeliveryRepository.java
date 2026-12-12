package com.expressai.persistence.webhookdelivery;

import com.expressai.domain.enums.WebhookDeliveryStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaWebhookDeliveryRepository
    extends JpaRepository<WebhookDeliveryJpaEntity, String> {

  List<WebhookDeliveryJpaEntity>
      findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
          WebhookDeliveryStatus status, Instant now, Pageable page);

  List<WebhookDeliveryJpaEntity> findByEndpointIdOrderByCreatedAtDesc(
      String endpointId, Pageable page);
}
