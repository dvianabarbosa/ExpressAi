package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.MetaEmbeddedSignupClient;
import com.expressai.application.port.out.WabaLookupException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Exchanges the Embedded Signup {@code code} for a business access token via
 * {@code GET /<version>/oauth/access_token?client_id&client_secret&code}. Uses a dedicated,
 * no-Authorization RestClient — the OAuth endpoint authenticates with the app id/secret as query
 * params, not the system-user bearer token. The returned token is not persisted by the caller;
 * the exchange just completes Meta's handshake and surfaces onboarding errors early.
 */
@Component
public class MetaGraphEmbeddedSignupClient implements MetaEmbeddedSignupClient {

  private static final Logger log = LoggerFactory.getLogger(MetaGraphEmbeddedSignupClient.class);

  private final RestClient client;
  private final String apiVersion;
  private final String appId;
  private final String appSecret;
  private final ObjectMapper mapper;

  public MetaGraphEmbeddedSignupClient(
      @Value("${expressai.whatsapp.embedded-signup.graph-base-url:https://graph.facebook.com}")
          String baseUrl,
      @Value("${expressai.whatsapp.embedded-signup.graph-version:${expressai.whatsapp.waba.api-version:v21.0}}")
          String apiVersion,
      @Value("${expressai.whatsapp.embedded-signup.app-id:}") String appId,
      @Value("${expressai.whatsapp.embedded-signup.app-secret:${expressai.whatsapp.waba.app-secret:}}")
          String appSecret,
      RestClient.Builder builder,
      ObjectMapper mapper) {
    this.client = builder.baseUrl(baseUrl).build();
    this.apiVersion = apiVersion;
    this.appId = appId;
    this.appSecret = appSecret;
    this.mapper = mapper;
  }

  @Override
  public String exchangeCodeForToken(String code) {
    String body = client.get()
        .uri(uriBuilder -> uriBuilder
            .path("/{v}/oauth/access_token")
            .queryParam("client_id", appId)
            .queryParam("client_secret", appSecret)
            .queryParam("code", code)
            .build(apiVersion))
        .retrieve()
        .body(String.class);
    String token = readAccessToken(body);
    if (token == null || token.isBlank()) {
      throw new IllegalStateException("Embedded Signup code exchange returned no access_token");
    }
    log.info("[coexistence] embedded-signup code exchanged for a business token");
    return token;
  }

  @Override
  public boolean grants(String businessToken, String wabaId, String phoneNumberId) {
    String after = null;
    // Bounded: a WABA holds a handful of numbers, never thousands.
    for (int page = 0; page < 10; page++) {
      JsonNode root = numbers(businessToken, wabaId, after);
      for (JsonNode number : root.path("data")) {
        if (phoneNumberId.equals(number.path("id").asText())) return true;
      }
      after = root.path("paging").path("cursors").path("after").asText("");
      if (after.isEmpty() || !root.path("paging").has("next")) return false;
    }
    return false;
  }

  private JsonNode numbers(String businessToken, String wabaId, String after) {
    try {
      String body = client.get()
          .uri(uri -> {
            uri.path("/{v}/{waba}/phone_numbers").queryParam("fields", "id").queryParam("limit", 100);
            if (after != null) uri.queryParam("after", "{after}");
            return after == null ? uri.build(apiVersion, wabaId) : uri.build(apiVersion, wabaId, after);
          })
          .headers(h -> h.setBearerAuth(businessToken))
          .retrieve()
          .body(String.class);
      return mapper.readTree(body == null ? "{}" : body);
    } catch (RestClientResponseException ex) {
      // Meta's body can name the account: keep it out of the answer to the browser.
      log.warn("[coexistence] sign-up ownership check refused httpStatus={} body={}",
          ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
      throw new WabaLookupException("Meta did not confirm this WhatsApp account. Connect it again.", ex);
    } catch (ResourceAccessException | JsonProcessingException ex) {
      throw new WabaLookupException("Meta did not answer. Connect the number again.", ex);
    }
  }

  private String readAccessToken(String body) {
    if (body == null || body.isBlank()) {
      return null;
    }
    try {
      JsonNode root = mapper.readTree(body);
      return root.path("access_token").asText(null);
    } catch (Exception ex) {
      return null;
    }
  }
}
