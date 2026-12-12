package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Subscribes this Tech Provider app to a client's WhatsApp Business Account via
 * {@code POST /<waba-id>/subscribed_apps}. Reuses {@code wabaGraphRestClient} so the call is
 * authenticated with our system-user token (which, with Advanced {@code whatsapp_business_management}
 * access, can subscribe to client WABAs shared through Embedded Signup).
 *
 * <p>Which webhook fields we then receive ({@code messages}, {@code smb_message_echoes},
 * {@code smb_app_state_sync}, {@code history}) is configured once at the app level in the Meta App
 * Dashboard's Webhooks settings — this call only binds the app to the account.
 *
 * <p><b>Webhook override (multi-product):</b> both products share one Meta app, but each
 * deployment must receive its own WABAs' events. When {@code webhook-override-url} is set
 * (HRExpress: {@code https://hrapp.expressai.bot/api/webhooks/whatsapp}), the subscribe call
 * carries {@code override_callback_uri} + {@code verify_token}, so Meta delivers this WABA's
 * webhooks there instead of the App Dashboard URL. Meta validates the override URL with the
 * usual GET challenge at subscribe time. Left blank (the main deployment), the call and
 * delivery behavior are exactly as before. Re-subscribing without the override clears it.
 */
@Component
public class GraphApiWabaSubscriptionAdapter implements WabaAppSubscriptionGateway {

  private static final Logger log = LoggerFactory.getLogger(GraphApiWabaSubscriptionAdapter.class);

  private final RestClient client;
  private final String apiVersion;
  private final String webhookOverrideUrl;
  private final String verifyToken;
  private final String appId;
  private final ObjectMapper mapper;

  public GraphApiWabaSubscriptionAdapter(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      @Value("${expressai.whatsapp.waba.webhook-override-url:}") String webhookOverrideUrl,
      @Value("${expressai.whatsapp.waba.verify-token:}") String verifyToken,
      @Value("${expressai.whatsapp.waba.app-id:}") String appId,
      ObjectMapper mapper) {
    this.client = wabaGraphRestClient;
    this.apiVersion = apiVersion;
    this.webhookOverrideUrl = webhookOverrideUrl == null ? "" : webhookOverrideUrl.trim();
    this.verifyToken = verifyToken;
    this.appId = appId == null ? "" : appId.trim();
    this.mapper = mapper;
  }

  @Override
  public void subscribeApp(String wabaId) {
    String body;
    if (webhookOverrideUrl.isEmpty()) {
      body = client.post()
          .uri("/{v}/{wabaId}/subscribed_apps", apiVersion, wabaId)
          .retrieve()
          .body(String.class);
    } else {
      body = client.post()
          .uri("/{v}/{wabaId}/subscribed_apps?override_callback_uri={url}&verify_token={token}",
              apiVersion, wabaId, webhookOverrideUrl, verifyToken)
          .retrieve()
          .body(String.class);
    }
    log.info("[coexistence] subscribed app to WABA {} override={} response={}",
        wabaId, webhookOverrideUrl.isEmpty() ? "none" : webhookOverrideUrl, LogText.bounded(body));
  }

  @Override
  public void unsubscribeApp(String wabaId) {
    String body = client.delete()
        .uri("/{v}/{wabaId}/subscribed_apps", apiVersion, wabaId)
        .retrieve()
        .body(String.class);
    log.info("[coexistence] unsubscribed app from WABA {} response={}", wabaId, LogText.bounded(body));
  }

  /** Reads {@code data[].whatsapp_business_api_data.id}. Without a configured app id any
   *  subscribed app counts — the token can only see apps of its own business anyway, and an
   *  empty {@code data} (a connected number whose subscription list reads back empty, 2026-10-22) is the case that matters. Read as
   *  a String and parsed here: Graph answers this edge as {@code text/javascript}, which no
   *  RestClient converter maps to {@code JsonNode}. */
  @Override
  public boolean isAppSubscribed(String wabaId) {
    String body = client.get()
        .uri("/{v}/{wabaId}/subscribed_apps", apiVersion, wabaId)
        .retrieve()
        .body(String.class);
    JsonNode data;
    try {
      data = mapper.readTree(body == null ? "{}" : body).path("data");
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("unreadable subscribed_apps for WABA " + wabaId, ex);
    }
    if (!data.isArray() || data.isEmpty()) {
      return false;
    }
    if (appId.isEmpty()) {
      return true;
    }
    for (JsonNode app : data) {
      if (appId.equals(app.path("whatsapp_business_api_data").path("id").asText())) {
        return true;
      }
    }
    return false;
  }
}
