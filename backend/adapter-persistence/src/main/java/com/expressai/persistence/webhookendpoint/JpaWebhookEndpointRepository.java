package com.expressai.persistence.webhookendpoint;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaWebhookEndpointRepository extends JpaRepository<WebhookEndpointJpaEntity, String> {

  List<WebhookEndpointJpaEntity> findByBotIdOrderByCreatedAtAsc(String botId);

  List<WebhookEndpointJpaEntity> findByBotIdAndEnabledTrue(String botId);
}
