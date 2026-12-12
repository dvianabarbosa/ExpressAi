package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WhatsappFlowGateway;
import com.expressai.domain.valuetype.SurveyQuestion;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adapter for WhatsApp Flow management on Meta's Graph API. Reuses {@code wabaGraphRestClient}
 * (same bearer token / base URL as messaging and templates), targeting the WABA-scoped
 * {@code /<waba-id>/flows} endpoint. Owns the Flow JSON wire format for the survey layout: one
 * terminal screen, each question rendered as a subheading plus the matching form component, and a
 * footer whose {@code complete} action echoes every answer back in the {@code nfm_reply}.
 */
@Component
public class WabaFlowGateway implements WhatsappFlowGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaFlowGateway.class);

  /** Flow JSON spec version the generated surveys target. */
  static final String FLOW_JSON_VERSION = "7.0";
  /** Entry (and only) screen id of a generated survey flow. */
  static final String SURVEY_SCREEN = "SURVEY";

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;

  public WabaFlowGateway(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      ObjectMapper mapper) {
    this.client = wabaGraphRestClient;
    this.apiVersion = apiVersion;
    this.mapper = mapper;
  }

  @Override
  public PublishedFlow publishSurveyFlow(PublishSurveyFlowCommand command) {
    Objects.requireNonNull(command, "command");
    String wabaId = requireNonBlank(command.wabaId(), "wabaId");
    Map<String, Object> payload = Map.of(
        "name", requireNonBlank(command.name(), "name"),
        "categories", List.of("SURVEY"),
        "flow_json", surveyFlowJson(command),
        "publish", true);
    try {
      String body = client.post()
          .uri("/{v}/{wabaId}/flows", apiVersion, wabaId)
          .body(payload)
          .retrieve()
          .body(String.class);
      JsonNode root = readTree(body);
      String id = text(root, "id");
      if (id == null || id.isBlank()) {
        throw new IllegalArgumentException(
            "WhatsApp flow creation returned no id" + validationErrors(root));
      }
      log.info("[waba-flow] published waba={} name={} id={}", wabaId, command.name(), id);
      return new PublishedFlow(id, SURVEY_SCREEN);
    } catch (RestClientResponseException ex) {
      throw graphError("publish", wabaId, ex);
    }
  }

  @Override
  public void deprecateFlow(String flowId) {
    String id = requireNonBlank(flowId, "flowId");
    try {
      client.post()
          .uri("/{v}/{flowId}/deprecate", apiVersion, id)
          .retrieve()
          .toBodilessEntity();
      log.info("[waba-flow] deprecated id={}", id);
    } catch (RestClientResponseException ex) {
      throw graphError("deprecate", id, ex);
    }
  }

  /** Serialized Flow JSON for a one-screen survey. Package-private for tests. */
  String surveyFlowJson(PublishSurveyFlowCommand command) {
    Labels labels = Labels.forLanguage(command.language());
    ObjectNode root = mapper.createObjectNode();
    root.put("version", FLOW_JSON_VERSION);
    ArrayNode screens = root.putArray("screens");
    ObjectNode screen = screens.addObject();
    screen.put("id", SURVEY_SCREEN);
    screen.put("title", requireNonBlank(command.screenTitle(), "screenTitle"));
    screen.put("terminal", true);
    ObjectNode layout = screen.putObject("layout");
    layout.put("type", "SingleColumnLayout");
    ObjectNode form = layout.putArray("children").addObject();
    form.put("type", "Form");
    form.put("name", "survey_form");
    ArrayNode children = form.putArray("children");
    ObjectNode completePayload = mapper.createObjectNode();
    for (SurveyQuestion question : command.questions()) {
      children.addObject()
          .put("type", "TextSubheading")
          .put("text", question.label());
      String field = question.fieldName();
      ObjectNode input = children.addObject();
      switch (question.type()) {
        case TEXT -> input.put("type", "TextArea").put("label", labels.textAnswer);
        case SINGLE_CHOICE -> {
          input.put("type", "RadioButtonsGroup").put("label", labels.pickOne);
          input.set("data-source", dataSource(question.options()));
        }
        case MULTI_CHOICE -> {
          input.put("type", "CheckboxGroup").put("label", labels.pickMany);
          input.set("data-source", dataSource(question.options()));
        }
      }
      input.put("name", field);
      input.put("required", question.required());
      completePayload.put(field, "${form." + field + "}");
    }
    ObjectNode footer = children.addObject();
    footer.put("type", "Footer");
    footer.put("label", requireNonBlank(command.submitLabel(), "submitLabel"));
    ObjectNode action = footer.putObject("on-click-action");
    action.put("name", "complete");
    action.set("payload", completePayload);
    return root.toString();
  }

  private ArrayNode dataSource(List<String> options) {
    ArrayNode out = mapper.createArrayNode();
    for (String option : options) {
      out.addObject()
          .put("id", SurveyQuestion.optionId(option))
          .put("title", option);
    }
    return out;
  }

  /** Generic (non-question) UI strings, by bot language. */
  private record Labels(String textAnswer, String pickOne, String pickMany) {
    static Labels forLanguage(String language) {
      if (language != null && language.toLowerCase(java.util.Locale.ROOT).startsWith("en")) {
        return new Labels("Your answer", "Pick one", "Pick one or more");
      }
      return new Labels("Tu respuesta", "Elige una opción", "Elige una o varias");
    }
  }

  private String validationErrors(JsonNode root) {
    JsonNode errors = root.path("validation_errors");
    return errors.isArray() && errors.size() > 0 ? ": " + errors.toString() : "";
  }

  /** Surfaces Meta's error message as a 400 (mapped from IllegalArgumentException) so the
   *  dashboard shows <em>why</em> a flow was rejected — same contract as template management. */
  private IllegalArgumentException graphError(
      String op, String targetId, RestClientResponseException ex) {
    String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
    log.warn("[waba-flow] {} failed target={} httpStatus={} body={}",
        op, targetId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
    return new IllegalArgumentException(
        message == null ? "WhatsApp flow " + op + " failed" : message);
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
