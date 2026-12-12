package com.expressai.domain.entity;

import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * An owner-registered URL that receives signed HTTP POSTs when subscribed events occur on the
 * bot. A bot may have many endpoints (each Zapier Zap, for instance, registers its own). The
 * {@code signingSecret} is held in plaintext by the domain and encrypted at rest by the
 * persistence layer, mirroring {@link Integration.SmtpCredentials}.
 */
public final class WebhookEndpoint {

  /** Consecutive delivery failures after which the endpoint is automatically disabled. */
  public static final int AUTO_DISABLE_THRESHOLD = 20;

  private final WebhookEndpointId id;
  private final BotId botId;
  private final Instant createdAt;
  private String url;
  private Set<WebhookEventType> events;
  private String signingSecret;
  private boolean enabled;
  private int consecutiveFailures;
  private Instant lastSuccessAt;
  private Instant lastFailureAt;
  private String lastError;
  private Instant autoDisabledAt;

  private WebhookEndpoint(
      WebhookEndpointId id, BotId botId, String url, Set<WebhookEventType> events,
      String signingSecret, Instant createdAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.signingSecret = requireNonBlank(signingSecret, "signingSecret");
    this.enabled = true;
    setUrl(url);
    setEvents(events);
  }

  public static WebhookEndpoint create(
      WebhookEndpointId id, BotId botId, String url, Set<WebhookEventType> events,
      String signingSecret, Instant now) {
    return new WebhookEndpoint(id, botId, url, events, signingSecret, now);
  }

  /** Rebuilds an endpoint from storage without re-running creation defaults. */
  public static WebhookEndpoint rehydrate(
      WebhookEndpointId id, BotId botId, String url, Set<WebhookEventType> events,
      String signingSecret, boolean enabled, int consecutiveFailures, Instant lastSuccessAt,
      Instant lastFailureAt, String lastError, Instant autoDisabledAt, Instant createdAt) {
    WebhookEndpoint endpoint =
        new WebhookEndpoint(id, botId, url, events, signingSecret, createdAt);
    endpoint.enabled = enabled;
    endpoint.consecutiveFailures = consecutiveFailures;
    endpoint.lastSuccessAt = lastSuccessAt;
    endpoint.lastFailureAt = lastFailureAt;
    endpoint.lastError = lastError;
    endpoint.autoDisabledAt = autoDisabledAt;
    return endpoint;
  }

  public void update(String url, Set<WebhookEventType> events) {
    setUrl(url);
    setEvents(events);
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
    if (enabled) {
      this.consecutiveFailures = 0;
      this.autoDisabledAt = null;
    }
  }

  public void rotateSecret(String newSecret) {
    this.signingSecret = requireNonBlank(newSecret, "newSecret");
  }

  public void recordSuccess(Instant now) {
    this.consecutiveFailures = 0;
    this.lastSuccessAt = Objects.requireNonNull(now, "now");
    this.lastError = null;
  }

  /** Records a failed delivery attempt; disables the endpoint at the failure threshold. */
  public void recordFailure(Instant now, String error) {
    this.consecutiveFailures++;
    this.lastFailureAt = Objects.requireNonNull(now, "now");
    this.lastError = error;
    if (enabled && consecutiveFailures >= AUTO_DISABLE_THRESHOLD) {
      this.enabled = false;
      this.autoDisabledAt = now;
    }
  }

  public boolean subscribesTo(WebhookEventType event) {
    return enabled && events.contains(event);
  }

  public WebhookEndpointId id() { return id; }
  public BotId botId() { return botId; }
  public String url() { return url; }
  public Set<WebhookEventType> events() { return Set.copyOf(events); }
  public String signingSecret() { return signingSecret; }
  public boolean isEnabled() { return enabled; }
  public int consecutiveFailures() { return consecutiveFailures; }
  public Optional<Instant> lastSuccessAt() { return Optional.ofNullable(lastSuccessAt); }
  public Optional<Instant> lastFailureAt() { return Optional.ofNullable(lastFailureAt); }
  public Optional<String> lastError() { return Optional.ofNullable(lastError); }
  public Optional<Instant> autoDisabledAt() { return Optional.ofNullable(autoDisabledAt); }
  public Instant createdAt() { return createdAt; }

  private void setUrl(String url) {
    this.url = requireNonBlank(url, "url");
  }

  private void setEvents(Set<WebhookEventType> events) {
    if (events == null || events.isEmpty()) {
      throw new IllegalArgumentException("events must not be empty");
    }
    this.events = EnumSet.copyOf(events);
  }

  private static String requireNonBlank(String value, String name) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(name + " must not be blank");
    }
    return value;
  }
}
