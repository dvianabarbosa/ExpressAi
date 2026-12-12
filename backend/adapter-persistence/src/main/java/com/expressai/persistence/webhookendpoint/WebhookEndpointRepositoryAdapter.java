package com.expressai.persistence.webhookendpoint;

import com.expressai.application.port.out.SecretCipher;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookEndpointId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Repository;

@Repository
public class WebhookEndpointRepositoryAdapter implements WebhookEndpointRepository {

  private final JpaWebhookEndpointRepository jpa;
  private final SecretCipher cipher;

  public WebhookEndpointRepositoryAdapter(JpaWebhookEndpointRepository jpa, SecretCipher cipher) {
    this.jpa = jpa;
    this.cipher = cipher;
  }

  @Override
  public Optional<WebhookEndpoint> findById(WebhookEndpointId id) {
    return jpa.findById(id.value()).map(this::toDomain);
  }

  @Override
  public List<WebhookEndpoint> findByBotId(BotId botId) {
    return jpa.findByBotIdOrderByCreatedAtAsc(botId.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<WebhookEndpoint> findEnabledByBotIdAndEvent(BotId botId, WebhookEventType event) {
    return jpa.findByBotIdAndEnabledTrue(botId.value()).stream()
        .map(this::toDomain)
        .filter(endpoint -> endpoint.subscribesTo(event))
        .toList();
  }

  @Override
  public WebhookEndpoint save(WebhookEndpoint endpoint) {
    WebhookEndpointJpaEntity row = jpa.findById(endpoint.id().value())
        .orElseGet(() -> new WebhookEndpointJpaEntity(
            endpoint.id().value(), endpoint.botId().value(), endpoint.createdAt()));
    row.setUrl(endpoint.url());
    row.setEvents(endpoint.events().stream().map(Enum::name).sorted().toList());
    row.setSigningSecret(cipher.encrypt(endpoint.signingSecret()));
    row.setEnabled(endpoint.isEnabled());
    row.setConsecutiveFailures(endpoint.consecutiveFailures());
    row.setLastSuccessAt(endpoint.lastSuccessAt().orElse(null));
    row.setLastFailureAt(endpoint.lastFailureAt().orElse(null));
    row.setLastError(endpoint.lastError().orElse(null));
    row.setAutoDisabledAt(endpoint.autoDisabledAt().orElse(null));
    jpa.save(row);
    return endpoint;
  }

  @Override
  public void deleteById(WebhookEndpointId id) {
    jpa.deleteById(id.value());
  }

  private WebhookEndpoint toDomain(WebhookEndpointJpaEntity row) {
    Set<WebhookEventType> events = EnumSet.noneOf(WebhookEventType.class);
    row.getEvents().forEach(name -> events.add(WebhookEventType.valueOf(name)));
    return WebhookEndpoint.rehydrate(
        WebhookEndpointId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getUrl(),
        events,
        cipher.decrypt(row.getSigningSecret()),
        row.isEnabled(),
        row.getConsecutiveFailures(),
        row.getLastSuccessAt(),
        row.getLastFailureAt(),
        row.getLastError(),
        row.getAutoDisabledAt(),
        row.getCreatedAt());
  }
}
