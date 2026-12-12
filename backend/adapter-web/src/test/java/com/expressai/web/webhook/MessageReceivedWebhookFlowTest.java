package com.expressai.web.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.in.RelayInboundWhatsappMessageUseCase.Command;
import com.expressai.application.port.out.WebhookDeliveryRepository;
import com.expressai.application.port.out.WebhookDispatchGateway;
import com.expressai.application.port.out.WebhookEndpointRepository;
import com.expressai.application.service.DispatchPendingWebhookDeliveriesService;
import com.expressai.application.service.RelayInboundMessageService;
import com.expressai.application.service.WebhookOutboxPublisherService;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.WebhookDelivery;
import com.expressai.domain.entity.WebhookEndpoint;
import com.expressai.domain.enums.WebhookDeliveryStatus;
import com.expressai.domain.enums.WebhookEventType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebhookDeliveryId;
import com.expressai.domain.id.WebhookEndpointId;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** relay → outbox → signed dispatch, with in-memory repositories and a recording HTTP gateway. */
class MessageReceivedWebhookFlowTest {

  private static final Instant NOW = Instant.parse("2026-10-20T08:01:02Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final String SECRET = "whsec_test_secret";
  private static final ObjectMapper JSON = new ObjectMapper();

  private final Map<String, WebhookEndpoint> endpointRows = new LinkedHashMap<>();
  private final Map<String, WebhookDelivery> deliveryRows = new LinkedHashMap<>();
  private final List<Sent> sent = new ArrayList<>();
  private final Set<String> processed = new HashSet<>();
  private final AtomicInteger ids = new AtomicInteger();
  private WebhookDispatchGateway.Result nextResult = WebhookDispatchGateway.Result.ok(200);
  private Instant clock = NOW;

  private RelayInboundMessageService relay;
  private DispatchPendingWebhookDeliveriesService dispatcher;

  record Sent(String url, String body, Map<String, String> headers) {}

  @BeforeEach
  void setUp() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Demoshop", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999", NOW);
    WebhookEndpointRepository endpoints = endpointRepo();
    WebhookDeliveryRepository deliveries = deliveryRepo();
    var publisher = new WebhookOutboxPublisherService(
        endpoints, deliveries, map -> {
          try {
            return JSON.writeValueAsString(map);
          } catch (Exception e) {
            throw new IllegalArgumentException(e);
          }
        }, () -> "evt_" + ids.incrementAndGet(), () -> clock);
    relay = new RelayInboundMessageService(
        botRepo(bot),
        processed::add, publisher, () -> clock);
    dispatcher = new DispatchPendingWebhookDeliveriesService(
        deliveries, endpoints,
        (url, body, headers) -> {
          sent.add(new Sent(url, body, headers));
          return nextResult;
        }, () -> clock);
  }

  private void subscribe(Set<WebhookEventType> events) {
    WebhookEndpoint endpoint = WebhookEndpoint.create(
        WebhookEndpointId.of("ep-1"), BOT_ID, "https://fl.example/webhooks/expressai", events,
        SECRET, NOW);
    endpointRows.put("ep-1", endpoint);
  }

  private Command text(String id, String text) {
    return new Command("PNID_1", id, "34611222333", text, null, null, NOW);
  }

  private Command button(String id, String payload, String ctx) {
    return new Command("PNID_1", id, "34611222333", "Aceptar", payload, ctx, NOW);
  }

  // ---- happy path ---------------------------------------------------------------------

  @Test
  void aButtonTapIsDeliveredSignedWithThePayloadUnchanged() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(button("wamid.IN1", "accept:K7QD2M", "wamid.OUT1"));
    dispatcher.run();

    assertThat(sent).hasSize(1);
    Sent delivery = sent.get(0);
    JsonNode body = JSON.readTree(delivery.body());
    assertThat(body.get("type").asText()).isEqualTo("message.received");
    assertThat(body.get("bot_id").asText()).isEqualTo("bot-1");
    assertThat(body.get("created_at").asText()).isEqualTo("2026-10-20T08:01:02Z");
    JsonNode data = body.get("data");
    assertThat(data.get("message_id").asText()).isEqualTo("wamid.IN1");
    assertThat(data.get("from").asText()).isEqualTo("+34611222333");
    assertThat(data.get("button_payload").asText()).isEqualTo("accept:K7QD2M");
    assertThat(data.get("context_message_id").asText()).isEqualTo("wamid.OUT1");
    assertThat(data.get("received_at").asText()).isEqualTo("2026-10-20T08:01:02Z");
  }

  @Test
  void aTypedMessageSetsTextAndLeavesTheButtonPayloadNull() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(text("wamid.IN2", "Sí"));
    dispatcher.run();

    JsonNode data = JSON.readTree(sent.get(0).body()).get("data");
    assertThat(data.get("text").asText()).isEqualTo("Sí");
    assertThat(data.get("button_payload").isNull()).isTrue();
    assertThat(data.get("context_message_id").isNull()).isTrue();
    assertThat(data.has("button_payload")).isTrue();
  }

  @Test
  void payloadsWithSeparatorsAndUnicodeRoundTripExactly() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    String payload = "accept:K7QD2M|ñ✓ \"q\" \\ /";
    relay.relay(button("wamid.IN3", payload, null));
    dispatcher.run();

    assertThat(JSON.readTree(sent.get(0).body()).get("data").get("button_payload").asText())
        .isEqualTo(payload);
  }

  @Test
  void theSignatureMatchesAnIndependentHmacOverTimestampDotRawBody() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(text("wamid.IN4", "Sí"));
    dispatcher.run();

    Sent delivery = sent.get(0);
    String timestamp = delivery.headers().get("X-ExpressAi-Timestamp");
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    byte[] digest = mac.doFinal((timestamp + "." + delivery.body()).getBytes(StandardCharsets.UTF_8));
    StringBuilder hex = new StringBuilder();
    for (byte b : digest) {
      hex.append(String.format("%02x", b));
    }
    assertThat(delivery.headers().get("X-ExpressAi-Signature")).isEqualTo("sha256=" + hex);
    assertThat(timestamp).isEqualTo(String.valueOf(NOW.getEpochSecond()));
  }

  @Test
  void theEventIdIsStableAcrossRetriesOfTheSameEvent() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(text("wamid.IN5", "Sí"));
    nextResult = WebhookDispatchGateway.Result.httpFailure(503);
    dispatcher.run();
    clock = NOW.plusSeconds(61); // first backoff is 1 minute
    nextResult = WebhookDispatchGateway.Result.ok(200);
    dispatcher.run();

    assertThat(sent).hasSize(2);
    String firstId = JSON.readTree(sent.get(0).body()).get("id").asText();
    String secondId = JSON.readTree(sent.get(1).body()).get("id").asText();
    assertThat(secondId).isEqualTo(firstId).startsWith("evt_");
    assertThat(sent.get(1).headers().get("X-ExpressAi-Delivery-Id")).isEqualTo(firstId);
    assertThat(sent.get(1).body()).isEqualTo(sent.get(0).body());
    assertThat(deliveryRows.get(firstId).status()).isEqualTo(WebhookDeliveryStatus.DELIVERED);
  }

  // ---- negatives ----------------------------------------------------------------------

  @Test
  void aBotWithoutASubscriptionGetsNothing() {
    relay.relay(text("wamid.IN6", "Sí"));
    dispatcher.run();
    assertThat(deliveryRows).isEmpty();
    assertThat(sent).isEmpty();
  }

  @Test
  void existingEndpointsSubscribedToOtherEventsGetNothing() {
    subscribe(EnumSet.of(WebhookEventType.ORDER_PAID, WebhookEventType.CUSTOMER_CREATED));
    relay.relay(text("wamid.IN7", "Sí"));
    dispatcher.run();
    assertThat(sent).isEmpty();
  }

  @Test
  void aDisabledEndpointGetsNothing() {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    endpointRows.get("ep-1").setEnabled(false);
    relay.relay(text("wamid.IN8", "Sí"));
    dispatcher.run();
    assertThat(sent).isEmpty();
  }

  @Test
  void aRedeliveredWamidProducesOneEvent() {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(text("wamid.DUP", "Sí"));
    relay.relay(text("wamid.DUP", "Sí"));
    assertThat(deliveryRows).hasSize(1);
  }

  @Test
  void anUnknownBusinessNumberEmitsNothing() {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(new Command("OTHER", "wamid.X", "34611222333", "Sí", null, null, NOW));
    assertThat(deliveryRows).isEmpty();
  }

  @Test
  void aMessageWithoutIdOrSenderEmitsNothing() {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(new Command("PNID_1", null, "34611222333", "Sí", null, null, NOW));
    relay.relay(new Command("PNID_1", "wamid.Y", " ", "Sí", null, null, NOW));
    relay.relay(new Command("PNID_1", "wamid.Z", null, "Sí", null, null, NOW));
    assertThat(deliveryRows).isEmpty();
  }

  @Test
  void aBlankTextIsDeliveredAsNull() throws Exception {
    subscribe(EnumSet.of(WebhookEventType.MESSAGE_RECEIVED));
    relay.relay(new Command("PNID_1", "wamid.B", "34611222333", "  ", null, null, null));
    dispatcher.run();
    JsonNode data = JSON.readTree(sent.get(0).body()).get("data");
    assertThat(data.get("text").isNull()).isTrue();
    // no receivedAt from Meta: falls back to the clock
    assertThat(data.get("received_at").asText()).isEqualTo("2026-10-20T08:01:02Z");
  }

  @Test
  void aBrokenOutboxNeverThrowsIntoTheWebhookThread() {
    var failing = new RelayInboundMessageService(
        botRepo(Bot.create(BOT_ID, UserId.of("u"), "B", "p", NOW)),
        id -> true, (bot, type, data) -> { throw new IllegalStateException("db down"); },
        () -> clock);
    failing.relay(text("wamid.F", "Sí"));
  }

  // ---- in-memory ports ----------------------------------------------------------------

  private com.expressai.application.port.out.BotRepository botRepo(Bot bot) {
    return (com.expressai.application.port.out.BotRepository) java.lang.reflect.Proxy.newProxyInstance(
        getClass().getClassLoader(),
        new Class<?>[] {com.expressai.application.port.out.BotRepository.class},
        (proxy, method, args) -> switch (method.getName()) {
          case "findByWhatsappPhoneNumberId" -> "PNID_1".equals(args[0]) ? Optional.of(bot) : Optional.empty();
          case "findById" -> Optional.of(bot);
          default -> throw new UnsupportedOperationException(method.getName());
        });
  }

  private WebhookEndpointRepository endpointRepo() {
    return new WebhookEndpointRepository() {
      @Override public Optional<WebhookEndpoint> findById(WebhookEndpointId id) {
        return Optional.ofNullable(endpointRows.get(id.value()));
      }
      @Override public List<WebhookEndpoint> findByBotId(BotId botId) {
        return new ArrayList<>(endpointRows.values());
      }
      @Override public List<WebhookEndpoint> findEnabledByBotIdAndEvent(BotId botId, WebhookEventType event) {
        return endpointRows.values().stream().filter(e -> e.subscribesTo(event)).toList();
      }
      @Override public WebhookEndpoint save(WebhookEndpoint endpoint) {
        endpointRows.put(endpoint.id().value(), endpoint);
        return endpoint;
      }
      @Override public void deleteById(WebhookEndpointId id) { endpointRows.remove(id.value()); }
    };
  }

  private WebhookDeliveryRepository deliveryRepo() {
    return new WebhookDeliveryRepository() {
      @Override public Optional<WebhookDelivery> findById(WebhookDeliveryId id) {
        return Optional.ofNullable(deliveryRows.get(id.value()));
      }
      @Override public List<WebhookDelivery> findDue(Instant now, int limit) {
        return deliveryRows.values().stream()
            .filter(d -> d.status() == WebhookDeliveryStatus.PENDING && !d.nextAttemptAt().isAfter(now))
            .limit(limit).toList();
      }
      @Override public List<WebhookDelivery> findRecentByEndpoint(WebhookEndpointId id, int limit) {
        return new ArrayList<>(deliveryRows.values());
      }
      @Override public WebhookDelivery save(WebhookDelivery delivery) {
        deliveryRows.put(delivery.id().value(), delivery);
        return delivery;
      }
    };
  }
}
