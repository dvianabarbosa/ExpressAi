package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WhatsappCommandGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adapter for a phone number's conversational-automation commands (the "/" autocomplete menu) on
 * Meta's Graph API. Reuses {@code wabaGraphRestClient} (same bearer token / base URL as messaging
 * and templates), targeting the phone-number-scoped endpoints.
 */
@Component
public class WabaCommandGateway implements WhatsappCommandGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaCommandGateway.class);

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;

  public WabaCommandGateway(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      ObjectMapper mapper) {
    this.client = wabaGraphRestClient;
    this.apiVersion = apiVersion;
    this.mapper = mapper;
  }

  @Override
  public List<Command> listCommands(String phoneNumberId) {
    String id = requireNonBlank(phoneNumberId, "phoneNumberId");
    try {
      String body = client.get()
          .uri(uri -> uri.path("/{v}/{phoneNumberId}")
              .queryParam("fields", "conversational_automation")
              .build(apiVersion, id))
          .retrieve()
          .body(String.class);
      JsonNode commands = readTree(body).path("conversational_automation").path("commands");
      List<Command> out = new ArrayList<>();
      if (commands.isArray()) {
        for (JsonNode c : commands) {
          String name = text(c, "command_name");
          if (name != null && !name.isBlank()) {
            String description = text(c, "command_description");
            out.add(new Command(name, description == null ? "" : description));
          }
        }
      }
      return out;
    } catch (RestClientResponseException ex) {
      throw graphError("list", id, ex);
    }
  }

  @Override
  public void replaceCommands(String phoneNumberId, List<Command> commands) {
    String id = requireNonBlank(phoneNumberId, "phoneNumberId");
    List<Map<String, Object>> payload = new ArrayList<>();
    for (Command command : commands == null ? List.<Command>of() : commands) {
      Map<String, Object> node = new LinkedHashMap<>();
      node.put("command_name", requireNonBlank(command.name(), "command name"));
      // Meta requires a description; fall back to the name for commands that carry none.
      node.put("command_description",
          command.description() == null || command.description().isBlank()
              ? command.name() : command.description());
      payload.add(node);
    }
    try {
      client.post()
          .uri("/{v}/{phoneNumberId}/conversational_automation", apiVersion, id)
          .body(Map.of("commands", payload))
          .retrieve()
          .toBodilessEntity();
      log.info("[waba-commands] replaced phoneNumber={} count={}", id, payload.size());
    } catch (RestClientResponseException ex) {
      throw graphError("replace", id, ex);
    }
  }

  private IllegalArgumentException graphError(
      String op, String targetId, RestClientResponseException ex) {
    String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
    log.warn("[waba-commands] {} failed target={} httpStatus={} body={}",
        op, targetId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
    return new IllegalArgumentException(
        message == null ? "WhatsApp command " + op + " failed" : message);
  }

  private String extractGraphErrorMessage(String body) {
    if (body == null || body.isBlank()) return null;
    try {
      JsonNode error = mapper.readTree(body).get("error");
      if (error == null) return null;
      JsonNode userMessage = error.get("error_user_msg");
      if (userMessage != null && !userMessage.asText().isBlank()) return userMessage.asText();
      JsonNode message = error.get("message");
      return message == null ? null : message.asText();
    } catch (Exception ignored) {
      return null;
    }
  }

  private JsonNode readTree(String body) {
    if (body == null || body.isBlank()) return mapper.createObjectNode();
    try {
      return mapper.readTree(body);
    } catch (Exception ex) {
      return mapper.createObjectNode();
    }
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return value == null || value.isNull() ? null : value.asText();
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
