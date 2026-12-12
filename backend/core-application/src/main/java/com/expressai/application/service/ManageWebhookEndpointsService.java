package com.expressai.application.service;

import com.expressai.application.port.in.ManageWebhookEndpointsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.JsonCodec;
import com.expressai.application.port.out.TokenGenerator;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public final class ManageWebhookEndpointsService implements ManageWebhookEndpointsUseCase {

  private final WebhookEndpointRepository endpoints;
  private final WebhookDeliveryRepository deliveries;
  private final BotRepository bots;
  private final TokenGenerator tokens;
  private final JsonCodec json;
  private final IdGenerator ids;
  private final Clock clock;
  private final boolean allowInsecureUrls;

  public ManageWebhookEndpointsService(
      WebhookEndpointRepository endpoints,
      WebhookDeliveryRepository deliveries,
      BotRepository bots,
      TokenGenerator tokens,
      JsonCodec json,
      IdGenerator ids,
      Clock clock,
      @Value("${expressai.webhooks.allow-insecure-urls:false}") boolean allowInsecureUrls) {
    this.endpoints = Objects.requireNonNull(endpoints, "endpoints");
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.tokens = Objects.requireNonNull(tokens, "tokens");
    this.json = Objects.requireNonNull(json, "json");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.allowInsecureUrls = allowInsecureUrls;
  }

  @Override
  public List<WebhookEndpoint> list(UserId requesterId, BotId botId) {
    authorize(requesterId, botId);
    return endpoints.findByBotId(botId);
  }

  @Override
  public Created create(
      UserId requesterId, BotId botId, String url, Set<WebhookEventType> events) {
    authorize(requesterId, botId);
    validateUrl(url);
    String secret = "whsec_" + tokens.generate();
    WebhookEndpoint endpoint = WebhookEndpoint.create(
        WebhookEndpointId.of(ids.newId()), botId, url, events, secret, clock.now());
    endpoints.save(endpoint);
    return new Created(endpoint, secret);
  }

  @Override
  public WebhookEndpoint update(
      UserId requesterId, BotId botId, WebhookEndpointId endpointId, String url,
      Set<WebhookEventType> events, boolean enabled) {
    authorize(requesterId, botId);
    validateUrl(url);
    WebhookEndpoint endpoint = requireEndpoint(botId, endpointId);
    endpoint.update(url, events);
    endpoint.setEnabled(enabled);
    return endpoints.save(endpoint);
  }

  @Override
  public void delete(UserId requesterId, BotId botId, WebhookEndpointId endpointId) {
    authorize(requesterId, botId);
    requireEndpoint(botId, endpointId);
    endpoints.deleteById(endpointId);
  }

  @Override
  public String rotateSecret(UserId requesterId, BotId botId, WebhookEndpointId endpointId) {
    authorize(requesterId, botId);
    WebhookEndpoint endpoint = requireEndpoint(botId, endpointId);
    String secret = "whsec_" + tokens.generate();
    endpoint.rotateSecret(secret);
    endpoints.save(endpoint);
    return secret;
  }

  @Override
  public void sendTest(UserId requesterId, BotId botId, WebhookEndpointId endpointId) {
    authorize(requesterId, botId);
    WebhookEndpoint endpoint = requireEndpoint(botId, endpointId);
    Instant now = clock.now();
    WebhookDeliveryId deliveryId = WebhookDeliveryId.of(ids.newId());
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("test", true);
    data.put("message", "ExpressAi webhook test delivery");
    Map<String, Object> envelope = new LinkedHashMap<>();
    envelope.put("id", deliveryId.value());
    envelope.put("type", WebhookEventType.CUSTOMER_UPDATED.wireName());
    envelope.put("created_at", now.toString());
    envelope.put("bot_id", botId.value());
    envelope.put("data", data);
    deliveries.save(WebhookDelivery.pending(
        deliveryId, endpoint.id(), botId, WebhookEventType.CUSTOMER_UPDATED,
        json.toJson(envelope), now));
  }

  @Override
  public List<WebhookDelivery> listDeliveries(
      UserId requesterId, BotId botId, WebhookEndpointId endpointId, int limit) {
    authorize(requesterId, botId);
    requireEndpoint(botId, endpointId);
    return deliveries.findRecentByEndpoint(endpointId, limit);
  }

  private void authorize(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INTEGRATIONS);
    }
  }

  private WebhookEndpoint requireEndpoint(BotId botId, WebhookEndpointId endpointId) {
    return endpoints.findById(endpointId)
        .filter(endpoint -> endpoint.botId().equals(botId))
        .orElseThrow(() -> new IllegalArgumentException(
            "webhook endpoint not found: " + endpointId));
  }

  /** SSRF guard: owner-supplied URLs must be https (http only when the dev flag allows it) and
   *  must not point at loopback/link-local/private addresses. */
  private void validateUrl(String url) {
    URI uri;
    try {
      uri = URI.create(url);
    } catch (RuntimeException e) {
      throw new IllegalArgumentException("invalid webhook url");
    }
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
    if (host.isBlank()) {
      throw new IllegalArgumentException("invalid webhook url: missing host");
    }
    if (!"https".equals(scheme) && !(allowInsecureUrls && "http".equals(scheme))) {
      throw new IllegalArgumentException("webhook url must use https");
    }
    if (!allowInsecureUrls && isPrivateHost(host)) {
      throw new IllegalArgumentException("webhook url host is not allowed");
    }
  }

  private static boolean isPrivateHost(String host) {
    if (host.equals("localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
      return true;
    }
    if (host.equals("::1") || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
      return true;
    }
    return host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")
        || host.startsWith("169.254.") || host.equals("0.0.0.0")
        || isPrivate172(host);
  }

  private static boolean isPrivate172(String host) {
    if (!host.startsWith("172.")) {
      return false;
    }
    String[] parts = host.split("\\.");
    if (parts.length < 2) {
      return false;
    }
    try {
      int second = Integer.parseInt(parts[1]);
      return second >= 16 && second <= 31;
    } catch (NumberFormatException e) {
      return false;
    }
  }
}
