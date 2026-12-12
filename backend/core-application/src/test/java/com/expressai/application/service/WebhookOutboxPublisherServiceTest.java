package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.JsonCodec;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.WebhookEndpointId;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebhookOutboxPublisherServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-18T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");

  @Mock private WebhookEndpointRepository endpoints;
  @Mock private WebhookDeliveryRepository deliveries;
  @Mock private JsonCodec json;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private WebhookOutboxPublisherService service;

  @BeforeEach
  void setUp() {
    service = new WebhookOutboxPublisherService(endpoints, deliveries, json, ids, clock);
  }

  private static WebhookEndpoint endpoint(String id) {
    return WebhookEndpoint.create(
        WebhookEndpointId.of(id), BOT_ID, "https://example.test/hook",
        EnumSet.of(WebhookEventType.ORDER_PAID), "whsec_x", NOW);
  }

  @Test
  void enqueuesOnePendingDeliveryPerSubscribedEndpoint() {
    when(endpoints.findEnabledByBotIdAndEvent(BOT_ID, WebhookEventType.ORDER_PAID))
        .thenReturn(List.of(endpoint("ep-1"), endpoint("ep-2")));
    when(clock.now()).thenReturn(NOW);
    AtomicInteger seq = new AtomicInteger();
    when(ids.newId()).thenAnswer(inv -> "dlv-" + seq.incrementAndGet());
    when(json.toJson(any())).thenReturn("{}");

    service.publish(BOT_ID, WebhookEventType.ORDER_PAID, Map.of("id", "pay-1"));

    ArgumentCaptor<WebhookDelivery> captor = ArgumentCaptor.forClass(WebhookDelivery.class);
    verify(deliveries, times(2)).save(captor.capture());
    assertThat(captor.getAllValues())
        .allSatisfy(delivery -> {
          assertThat(delivery.status()).isEqualTo(WebhookDeliveryStatus.PENDING);
          assertThat(delivery.nextAttemptAt()).isEqualTo(NOW);
          assertThat(delivery.eventType()).isEqualTo(WebhookEventType.ORDER_PAID);
        });
    assertThat(captor.getAllValues())
        .extracting(delivery -> delivery.endpointId().value())
        .containsExactlyInAnyOrder("ep-1", "ep-2");
  }

  @Test
  void noSubscribersIsANoOp() {
    when(endpoints.findEnabledByBotIdAndEvent(BOT_ID, WebhookEventType.CUSTOMER_CREATED))
        .thenReturn(List.of());

    service.publish(BOT_ID, WebhookEventType.CUSTOMER_CREATED, Map.of());

    verify(deliveries, never()).save(any());
  }

  @Test
  void repositoryFailureIsSwallowedNotPropagated() {
    when(endpoints.findEnabledByBotIdAndEvent(any(), any()))
        .thenThrow(new RuntimeException("db down"));

    assertThatCode(() -> service.publish(BOT_ID, WebhookEventType.ORDER_PAID, Map.of()))
        .doesNotThrowAnyException();
  }
}
