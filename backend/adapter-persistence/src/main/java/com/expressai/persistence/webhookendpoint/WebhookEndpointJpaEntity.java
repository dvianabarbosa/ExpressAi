package com.expressai.persistence.webhookendpoint;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpointJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "url", nullable = false)
  private String url;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "events", columnDefinition = "jsonb", nullable = false)
  private List<String> events;

  /** AES-GCM ciphertext (SecretCipher); never the plaintext secret. */
  @Column(name = "signing_secret", nullable = false)
  private String signingSecret;

  @Column(name = "enabled", nullable = false)
  private boolean enabled;

  @Column(name = "consecutive_failures", nullable = false)
  private int consecutiveFailures;

  @Column(name = "last_success_at")
  private Instant lastSuccessAt;

  @Column(name = "last_failure_at")
  private Instant lastFailureAt;

  @Column(name = "last_error")
  private String lastError;

  @Column(name = "auto_disabled_at")
  private Instant autoDisabledAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected WebhookEndpointJpaEntity() {}

  public WebhookEndpointJpaEntity(String id, String botId, Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getUrl() { return url; }
  public List<String> getEvents() { return events; }
  public String getSigningSecret() { return signingSecret; }
  public boolean isEnabled() { return enabled; }
  public int getConsecutiveFailures() { return consecutiveFailures; }
  public Instant getLastSuccessAt() { return lastSuccessAt; }
  public Instant getLastFailureAt() { return lastFailureAt; }
  public String getLastError() { return lastError; }
  public Instant getAutoDisabledAt() { return autoDisabledAt; }
  public Instant getCreatedAt() { return createdAt; }

  public void setUrl(String url) { this.url = url; }
  public void setEvents(List<String> events) {
    this.events = (events == null) ? null : new ArrayList<>(events);
  }
  public void setSigningSecret(String signingSecret) { this.signingSecret = signingSecret; }
  public void setEnabled(boolean enabled) { this.enabled = enabled; }
  public void setConsecutiveFailures(int consecutiveFailures) {
    this.consecutiveFailures = consecutiveFailures;
  }
  public void setLastSuccessAt(Instant lastSuccessAt) { this.lastSuccessAt = lastSuccessAt; }
  public void setLastFailureAt(Instant lastFailureAt) { this.lastFailureAt = lastFailureAt; }
  public void setLastError(String lastError) { this.lastError = lastError; }
  public void setAutoDisabledAt(Instant autoDisabledAt) { this.autoDisabledAt = autoDisabledAt; }
}
