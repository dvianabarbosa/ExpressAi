package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WabaLookupException;
import com.expressai.application.port.out.WabaPhoneNumberDirectory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** {@code GET /<waba-id>/phone_numbers} with the platform system-user token baked into the shared
 *  {@code wabaGraphRestClient}. A WABA that is no longer shared with that token answers Graph
 *  100/33, which surfaces here as Meta's own message. */
@Component
public class GraphApiWabaPhoneNumberDirectory implements WabaPhoneNumberDirectory {

  private static final Logger log = LoggerFactory.getLogger(GraphApiWabaPhoneNumberDirectory.class);

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;

  public GraphApiWabaPhoneNumberDirectory(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v23.0}") String apiVersion,
      ObjectMapper mapper) {
    this.client = Objects.requireNonNull(wabaGraphRestClient, "wabaGraphRestClient");
    this.apiVersion = Objects.requireNonNull(apiVersion, "apiVersion");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
  }

  @Override
  public List<WabaPhoneNumber> listPhoneNumbers(String wabaId) {
    String body;
    try {
      body = client.get()
          .uri("/{v}/{wabaId}/phone_numbers"
                  + "?fields=id,display_phone_number,verified_name,is_on_biz_app&limit=100",
              apiVersion, wabaId)
          .retrieve()
          .body(String.class);
    } catch (RestClientResponseException ex) {
      log.warn("[waba-directory] phone_numbers refused wabaId={} httpStatus={} body={}",
          wabaId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
      String message = graphErrorMessage(ex.getResponseBodyAsString());
      throw new WabaLookupException(
          message == null ? "Meta refused the lookup (HTTP " + ex.getStatusCode().value() + ")"
              : message,
          ex);
    } catch (ResourceAccessException ex) {
      log.warn("[waba-directory] phone_numbers transport failure wabaId={}: {}",
          wabaId, ex.getMessage());
      throw new WabaLookupException("Meta did not respond in time", ex);
    }

    List<WabaPhoneNumber> numbers = new ArrayList<>();
    try {
      JsonNode data = mapper.readTree(body == null ? "{}" : body).path("data");
      for (JsonNode n : data) {
        numbers.add(new WabaPhoneNumber(
            n.path("id").asText(""),
            n.path("display_phone_number").asText(null),
            n.path("verified_name").asText(null),
            n.path("is_on_biz_app").asBoolean(false)));
      }
    } catch (IOException ex) {
      throw new WabaLookupException("Meta answered with an unreadable phone number list", ex);
    }
    log.info("[waba-directory] wabaId={} holds {} number(s)", wabaId, numbers.size());
    return numbers;
  }

  private String graphErrorMessage(String body) {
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
    } catch (IOException ex) {
      return null;
    }
  }
}
