package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.CoexistenceSyncException;
import com.expressai.application.port.out.WhatsappCoexistenceGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Coexistence-only Cloud API calls (spec 2026-09-09-muted-contacts §5). The bearer token is
 *  baked into the shared {@code wabaGraphRestClient} bean (platform system user). */
@Component
public class WabaCoexistenceGateway implements WhatsappCoexistenceGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaCoexistenceGateway.class);

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;

  public WabaCoexistenceGateway(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v23.0}") String apiVersion,
      ObjectMapper mapper) {
    this.client = Objects.requireNonNull(wabaGraphRestClient, "wabaGraphRestClient");
    this.apiVersion = Objects.requireNonNull(apiVersion, "apiVersion");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  @Override
  public void requestContactSync(String phoneNumberId) {
    Map<String, Object> payload = Map.of(
        "messaging_product", "whatsapp",
        "sync_type", "smb_app_state_sync");
    try {
      client.post()
          .uri("/{version}/{phoneNumberId}/smb_app_data", apiVersion, phoneNumberId)
          .contentType(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .toBodilessEntity();
    } catch (RestClientResponseException ex) {
      String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
      log.warn("[waba-coexistence] contact sync request failed phoneNumberId={} httpStatus={} body={}",
          phoneNumberId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
      throw new CoexistenceSyncException(
          message == null ? "WhatsApp contact sync failed (HTTP " + ex.getStatusCode().value() + ")"
              : message,
          ex);
    } catch (ResourceAccessException ex) {
      log.warn("[waba-coexistence] contact sync transport failure phoneNumberId={}: {}",
          phoneNumberId, ex.getMessage());
      throw new CoexistenceSyncException("Meta did not respond in time", ex);
    }
    log.info("[waba-coexistence] contact sync requested phoneNumberId={}", phoneNumberId);
  }

  private String extractGraphErrorMessage(String body) {
    if (body == null || body.isBlank()) {
      return null;
    }
    try {
      JsonNode error = mapper.readTree(body).get("error");
      if (error == null) {
        return null;
      }
      JsonNode userMsg = error.get("error_user_msg");
      if (userMsg != null && !userMsg.asText().isBlank()) {
        return userMsg.asText();
      }
      JsonNode msg = error.get("message");
      return msg == null ? null : msg.asText();
    } catch (java.io.IOException ex) {
      return null;
    }
  }
}
