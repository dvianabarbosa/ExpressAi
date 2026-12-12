package com.expressai.web.integration;

import com.expressai.application.port.in.ManageWebhookEndpointsUseCase;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebhookEndpointId;
import com.expressai.web.security.CurrentUser;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-facing webhook-endpoint CRUD behind the dashboard Integrations tab. Secrets appear only
 *  in create/rotate responses; list/update responses never carry them. */
@RestController
@RequestMapping("/api/bots/{id}/webhook-endpoints")
public class WebhookEndpointController {

  private static final int DELIVERIES_LIMIT = 20;

  private final ManageWebhookEndpointsUseCase endpoints;

  public WebhookEndpointController(ManageWebhookEndpointsUseCase endpoints) {
    this.endpoints = endpoints;
  }

  @GetMapping
  public List<EndpointResponse> list(@CurrentUser UserId userId, @PathVariable("id") String id) {
    return endpoints.list(userId, BotId.of(id)).stream()
        .map(endpoint -> EndpointResponse.from(endpoint, null))
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public EndpointResponse create(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @Valid @RequestBody UpsertRequest request) {
    ManageWebhookEndpointsUseCase.Created created =
        endpoints.create(userId, BotId.of(id), request.url(), request.eventTypes());
    return EndpointResponse.from(created.endpoint(), created.secret());
  }

  @PutMapping("/{endpointId}")
  public EndpointResponse update(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("endpointId") String endpointId,
      @Valid @RequestBody UpsertRequest request) {
    WebhookEndpoint updated = endpoints.update(
        userId, BotId.of(id), WebhookEndpointId.of(endpointId), request.url(),
        request.eventTypes(), request.enabled() == null || request.enabled());
    return EndpointResponse.from(updated, null);
  }

  @DeleteMapping("/{endpointId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("endpointId") String endpointId) {
    endpoints.delete(userId, BotId.of(id), WebhookEndpointId.of(endpointId));
  }

  @PostMapping("/{endpointId}/rotate-secret")
  public SecretResponse rotateSecret(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("endpointId") String endpointId) {
    return new SecretResponse(
        endpoints.rotateSecret(userId, BotId.of(id), WebhookEndpointId.of(endpointId)));
  }

  @PostMapping("/{endpointId}/test")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void sendTest(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("endpointId") String endpointId) {
    endpoints.sendTest(userId, BotId.of(id), WebhookEndpointId.of(endpointId));
  }

  @GetMapping("/{endpointId}/deliveries")
  public List<DeliveryResponse> listDeliveries(
      @CurrentUser UserId userId,
      @PathVariable("id") String id,
      @PathVariable("endpointId") String endpointId) {
    return endpoints
        .listDeliveries(userId, BotId.of(id), WebhookEndpointId.of(endpointId), DELIVERIES_LIMIT)
        .stream()
        .map(DeliveryResponse::from)
        .toList();
  }

  record UpsertRequest(
      @NotBlank @Size(max = 2048) String url,
      @NotEmpty List<String> events,
      Boolean enabled) {

    Set<WebhookEventType> eventTypes() {
      Set<WebhookEventType> types = EnumSet.noneOf(WebhookEventType.class);
      for (String event : events) {
        types.add(WebhookEventType.fromWireName(event));
      }
      return types;
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record EndpointResponse(
      String id,
      String url,
      List<String> events,
      boolean enabled,
      int consecutiveFailures,
      String lastSuccessAt,
      String lastFailureAt,
      String lastError,
      String autoDisabledAt,
      String createdAt,
      String secret) {

    static EndpointResponse from(WebhookEndpoint endpoint, String secret) {
      return new EndpointResponse(
          endpoint.id().value(),
          endpoint.url(),
          endpoint.events().stream().map(WebhookEventType::wireName).sorted().toList(),
          endpoint.isEnabled(),
          endpoint.consecutiveFailures(),
          endpoint.lastSuccessAt().map(Object::toString).orElse(null),
          endpoint.lastFailureAt().map(Object::toString).orElse(null),
          endpoint.lastError().orElse(null),
          endpoint.autoDisabledAt().map(Object::toString).orElse(null),
          endpoint.createdAt().toString(),
          secret);
    }
  }

  record SecretResponse(String secret) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record DeliveryResponse(
      String id,
      String eventType,
      String status,
      int attemptCount,
      String nextAttemptAt,
      String lastAttemptAt,
      Integer lastResponseCode,
      String lastError,
      String createdAt,
      String deliveredAt) {

    static DeliveryResponse from(WebhookDelivery delivery) {
      return new DeliveryResponse(
          delivery.id().value(),
          delivery.eventType().wireName(),
          delivery.status().name().toLowerCase(),
          delivery.attemptCount(),
          delivery.nextAttemptAt() == null ? null : delivery.nextAttemptAt().toString(),
          delivery.lastAttemptAt().map(Object::toString).orElse(null),
          delivery.lastResponseCode().orElse(null),
          delivery.lastError().orElse(null),
          delivery.createdAt().toString(),
          delivery.deliveredAt().map(Object::toString).orElse(null));
    }
  }
}
