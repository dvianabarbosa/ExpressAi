package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WabaPhoneRegistrationGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Calls {@code POST /<phoneNumberId>/register} on Meta's Graph API. Reuses {@code wabaGraphRestClient}
 * so the same bearer token and base URL that drive outbound message sending also drive registration.
 */
@Component
public class GraphApiWabaPhoneRegistrationAdapter implements WabaPhoneRegistrationGateway {

  private static final Logger log = LoggerFactory.getLogger(GraphApiWabaPhoneRegistrationAdapter.class);

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;

  public GraphApiWabaPhoneRegistrationAdapter(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      ObjectMapper mapper) {
    this.client = wabaGraphRestClient;
    this.apiVersion = apiVersion;
    this.mapper = mapper;
  }

  @Override
  public RegistrationResult register(String phoneNumberId, String pin) {
    try {
      String body = client.post()
          .uri("/{v}/{pnid}/register", apiVersion, phoneNumberId)
          .body(Map.of("messaging_product", "whatsapp", "pin", pin))
          .retrieve()
          .body(String.class);
      log.info("[waba-register] OK phone={} response={}", phoneNumberId, LogText.bounded(body));
      return RegistrationResult.OK;
    } catch (RestClientResponseException ex) {
      return classify(phoneNumberId, ex);
    } catch (RuntimeException ex) {
      log.warn("[waba-register] unexpected failure phone={}: {}", phoneNumberId, ex.toString());
      return RegistrationResult.UNKNOWN_ERROR;
    }
  }

  private RegistrationResult classify(String phoneNumberId, RestClientResponseException ex) {
    int code = extractGraphErrorCode(ex.getResponseBodyAsString());
    HttpStatusCode status = ex.getStatusCode();
    log.warn(
        "[waba-register] failed phone={} httpStatus={} graphCode={} body={}",
        phoneNumberId,
        status.value(),
        code,
        LogText.bounded(ex.getResponseBodyAsString()));
    return switch (code) {
      case 133005 -> RegistrationResult.PIN_MISMATCH;
      case 100, 190, 200 -> RegistrationResult.NOT_AUTHORIZED;
      case 4, 17, 32 -> RegistrationResult.RATE_LIMITED;
      default -> RegistrationResult.UNKNOWN_ERROR;
    };
  }

  private int extractGraphErrorCode(String body) {
    if (body == null || body.isBlank()) return -1;
    try {
      JsonNode root = mapper.readTree(body);
      JsonNode error = root.get("error");
      if (error == null) return -1;
      JsonNode code = error.get("code");
      return code == null ? -1 : code.asInt(-1);
    } catch (Exception ignored) {
      return -1;
    }
  }
}
