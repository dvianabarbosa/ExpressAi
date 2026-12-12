package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookDispatchGateway;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DispatchPendingWebhookDeliveriesServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-18T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final WebhookEndpointId ENDPOINT_ID = WebhookEndpointId.of("ep-1");

  @Mock private WebhookDeliveryRepository deliveries;
  @Mock private WebhookEndpointRepository endpoints;
  @Mock private WebhookDispatchGateway gateway;
  @Mock private Clock clock;

  private DispatchPendingWebhookDeliveriesService service;

  @BeforeEach
  void setUp() {
    service = new DispatchPendingWebhookDeliveriesService(deliveries, endpoints, gateway, clock);
  }

  private static WebhookEndpoint endpoint() {
    return WebhookEndpoint.create(
        ENDPOINT_ID, BOT_ID, "https://example.test/hook",
        EnumSet.of(WebhookEventType.ORDER_PAID), "whsec_x", NOW.minusSeconds(3600));
  }

  private static WebhookDelivery pendingDelivery() {
    return WebhookDelivery.pending(
        WebhookDeliveryId.of("dlv-1"), ENDPOINT_ID, BOT_ID, WebhookEventType.ORDER_PAID,
        "{\"id\":\"dlv-1\"}", NOW.minusSeconds(60));
  }

  @Test
  void claimsAttemptBeforeDispatchAndMarksDeliveredOn2xx() {
    WebhookDelivery delivery = pendingDelivery();
    WebhookEndpoint ep = endpoint();
    when(clock.now()).thenReturn(NOW);
    when(deliveries.findDue(NOW, 50)).thenReturn(List.of(delivery));
    when(endpoints.findById(ENDPOINT_ID)).thenReturn(Optional.of(ep));
    when(gateway.deliver(anyString(), anyString(), anyMap()))
        .thenReturn(WebhookDispatchGateway.Result.ok(200));

    var result = service.run();

    // Claim-before-send: the bumped attempt must hit storage before the HTTP call.
    InOrder order = inOrder(deliveries, gateway);
    order.verify(deliveries).save(delivery);
    order.verify(gateway).deliver(anyString(), anyString(), anyMap());
    order.verify(deliveries).save(delivery);

    assertThat(result.delivered()).isEqualTo(1);
    assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.DELIVERED);
    assertThat(delivery.attemptCount()).isEqualTo(1);
    assertThat(ep.lastSuccessAt()).contains(NOW);
  }

  @Test
  void failureBacksOffAndFeedsEndpointCircuitBreaker() {
    WebhookDelivery delivery = pendingDelivery();
    WebhookEndpoint ep = endpoint();
    when(clock.now()).thenReturn(NOW);
    when(deliveries.findDue(NOW, 50)).thenReturn(List.of(delivery));
    when(endpoints.findById(ENDPOINT_ID)).thenReturn(Optional.of(ep));
    when(gateway.deliver(anyString(), anyString(), anyMap()))
        .thenReturn(WebhookDispatchGateway.Result.httpFailure(500));

    var result = service.run();

    assertThat(result.failed()).isEqualTo(1);
    assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.PENDING);
    assertThat(delivery.nextAttemptAt()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
    assertThat(delivery.lastResponseCode()).contains(500);
    assertThat(ep.consecutiveFailures()).isEqualTo(1);
    verify(endpoints).save(ep);
  }

  @Test
  void deadAfterMaxAttempts() {
    WebhookDelivery delivery = pendingDelivery();
    when(clock.now()).thenReturn(NOW);
    when(deliveries.findDue(NOW, 50)).thenReturn(List.of(delivery));
    when(endpoints.findById(ENDPOINT_ID)).thenReturn(Optional.of(endpoint()));
    when(gateway.deliver(anyString(), anyString(), anyMap()))
        .thenReturn(WebhookDispatchGateway.Result.transportFailure("connect timeout"));

    for (int attempt = 0; attempt < WebhookDelivery.MAX_ATTEMPTS; attempt++) {
      service.run();
    }

    assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.DEAD);
    assertThat(delivery.attemptCount()).isEqualTo(WebhookDelivery.MAX_ATTEMPTS);
  }

  @Test
  void missingOrDisabledEndpointAbandonsTheDelivery() {
    WebhookDelivery delivery = pendingDelivery();
    when(clock.now()).thenReturn(NOW);
    when(deliveries.findDue(NOW, 50)).thenReturn(List.of(delivery));
    when(endpoints.findById(ENDPOINT_ID)).thenReturn(Optional.empty());

    service.run();

    assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.DEAD);
    verify(gateway, never()).deliver(anyString(), anyString(), anyMap());
    verify(deliveries).save(delivery);
  }

  @Test
  void endpointAutoDisablesAtFailureThreshold() {
    WebhookEndpoint ep = endpoint();
    for (int i = 0; i < WebhookEndpoint.AUTO_DISABLE_THRESHOLD; i++) {
      ep.recordFailure(NOW, "HTTP 500");
    }
    assertThat(ep.isEnabled()).isFalse();
    assertThat(ep.autoDisabledAt()).contains(NOW);

    ep.setEnabled(true);
    assertThat(ep.consecutiveFailures()).isZero();
    assertThat(ep.autoDisabledAt()).isEmpty();

    ep.recordFailure(NOW, "HTTP 500");
    ep.recordSuccess(NOW);
    assertThat(ep.consecutiveFailures()).isZero();
    assertThat(ep.lastError()).isEmpty();
  }

  @Test
  void backoffScheduleProgresses() {
    WebhookDelivery delivery = pendingDelivery();
    Duration[] expected = {
      Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15),
      Duration.ofHours(1), Duration.ofHours(4), Duration.ofHours(12),
    };
    for (Duration backoff : expected) {
      delivery.claimAttempt(NOW);
      assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.PENDING);
      assertThat(delivery.nextAttemptAt()).isEqualTo(NOW.plus(backoff));
    }
    delivery.claimAttempt(NOW);
    assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.DEAD);
  }
}
