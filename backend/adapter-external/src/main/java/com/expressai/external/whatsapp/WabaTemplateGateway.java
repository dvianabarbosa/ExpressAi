package com.expressai.external.whatsapp;

import com.expressai.application.i18n.MarketingOptOutKeywords;
import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.Authentication;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * Adapter for WhatsApp message-template management on Meta's Graph API. Reuses
 * {@code wabaGraphRestClient} (same bearer token / base URL as messaging), but targets the
 * WABA-scoped endpoint {@code /<waba-id>/message_templates}.
 */
@Component
public class WabaTemplateGateway implements WhatsappTemplateGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaTemplateGateway.class);

  private final RestClient client;
  private final String apiVersion;
  private final String appId;
  private final String accessToken;
  private final ObjectMapper mapper;

  public WabaTemplateGateway(
      RestClient wabaGraphRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      @Value("${expressai.whatsapp.waba.app-id:}") String appId,
      @Value("${expressai.whatsapp.waba.access-token:}") String accessToken,
      ObjectMapper mapper) {
    this.client = wabaGraphRestClient;
    this.apiVersion = apiVersion;
    this.appId = appId;
    this.accessToken = accessToken;
    this.mapper = mapper;
  }

  @Override
  public TemplateSummary createTemplate(CreateTemplateCommand command) {
    Objects.requireNonNull(command, "command");
    String wabaId = requireNonBlank(command.wabaId(), "wabaId");
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("name", requireNonBlank(command.name(), "name"));
    payload.put("language", requireNonBlank(command.language(), "language"));
    payload.put("category", Objects.requireNonNull(command.category(), "category").name());
    if (command.authentication() != null) {
      payload.put("components", authenticationComponents(command.authentication()));
    } else {
      List<Map<String, Object>> components = componentsPayload(command.components());
      Map<String, Object> buttons = buttonsPayload(command.quickReplyButtons());
      if (buttons != null) {
        components.add(buttons);
      }
      payload.put("components", components);
    }

    try {
      String body = client.post()
          .uri("/{v}/{wabaId}/message_templates", apiVersion, wabaId)
          .body(payload)
          .retrieve()
          .body(String.class);
      JsonNode root = readTree(body);
      String id = text(root, "id");
      String status = firstNonBlank(text(root, "status"), "PENDING");
      String category = firstNonBlank(text(root, "category"), command.category().name());
      log.info("[waba-template] created waba={} name={} id={} status={}",
          wabaId, command.name(), id, status);
      return new TemplateSummary(id, command.name(), status, category, command.language());
    } catch (RestClientResponseException ex) {
      throw graphError("create", wabaId, ex);
    }
  }

  @Override
  public List<TemplateSummary> listTemplates(String wabaId) {
    String id = requireNonBlank(wabaId, "wabaId");
    try {
      List<TemplateSummary> out = new ArrayList<>();
      var seen = new java.util.HashSet<String>();
      String cursor = null;
      do {
        // Use the cursor on our configured Graph host. Never follow a URL bearing credentials.
        String after = cursor;
        String body = client.get()
            .uri(uri -> uri.path("/{v}/{wabaId}/message_templates")
                .queryParam("fields", "name,status,category,language,id,components")
                .queryParam("limit", 200)
                .queryParamIfPresent("after", java.util.Optional.ofNullable(after))
                .build(apiVersion, id))
            .retrieve()
            .body(String.class);
        JsonNode page = readTree(body);
        JsonNode data = page.path("data");
        if (!data.isArray()) throw new IllegalArgumentException("Invalid template list");
        for (JsonNode t : data) out.add(toSummary(t));
        JsonNode paging = page.path("paging");
        if (!paging.hasNonNull("next")) break;
        cursor = text(paging.path("cursors"), "after");
        if (cursor == null || !seen.add(cursor)) throw new IllegalArgumentException("Invalid cursor");
      } while (true);
      return out;
    } catch (RestClientResponseException ex) {
      throw graphError("list", id, ex);
    }
  }

  @Override
  public void editTemplate(EditTemplateCommand command) {
    Objects.requireNonNull(command, "command");
    String templateId = requireNonBlank(command.templateId(), "templateId");
    Map<String, Object> payload = new LinkedHashMap<>();
    if (command.category() != null) {
      payload.put("category", command.category().name());
    }
    List<Map<String, Object>> components = componentsPayload(command.components());
    Map<String, Object> buttons = buttonsPayload(command.quickReplyButtons());
    if (buttons != null) {
      components.add(buttons);
    }
    payload.put("components", components);
    try {
      client.post()
          .uri("/{v}/{templateId}", apiVersion, templateId)
          .body(payload)
          .retrieve()
          .toBodilessEntity();
      log.info("[waba-template] edited id={}", templateId);
    } catch (RestClientResponseException ex) {
      throw graphError("edit", templateId, ex);
    }
  }

  @Override
  public void deleteTemplate(String wabaId, String name) {
    String id = requireNonBlank(wabaId, "wabaId");
    String templateName = requireNonBlank(name, "name");
    try {
      client.delete()
          .uri(uri -> uri.path("/{v}/{wabaId}/message_templates")
              .queryParam("name", templateName)
              .build(apiVersion, id))
          .retrieve()
          .toBodilessEntity();
      log.info("[waba-template] deleted waba={} name={}", id, templateName);
    } catch (RestClientResponseException ex) {
      throw graphError("delete", id, ex);
    }
  }

  /** Meta's Resumable Upload API: open a session on the app node, then push the bytes in one shot.
   *  The upload leg authenticates with {@code Authorization: OAuth <token>} (not Bearer) and the
   *  {@code file_offset} header, per the Graph API docs. Returns the {@code h:...} asset handle
   *  that a template's IMAGE header example references. */
  @Override
  public String uploadHeaderImage(byte[] bytes, String mimeType) {
    if (appId == null || appId.isBlank()) {
      throw new IllegalStateException(
          "META_APP_ID is not configured — required to upload template header images");
    }
    Objects.requireNonNull(bytes, "bytes");
    requireNonBlank(mimeType, "mimeType");
    try {
      String sessionBody = client.post()
          .uri(uri -> uri.path("/{v}/{appId}/uploads")
              .queryParam("file_length", bytes.length)
              .queryParam("file_type", mimeType)
              .build(apiVersion, appId))
          .retrieve()
          .body(String.class);
      String sessionId = text(readTree(sessionBody), "id");
      if (sessionId == null || sessionId.isBlank()) {
        throw new IllegalStateException("Meta upload session returned no id");
      }
      // The session id ("upload:...?sig=...") goes in verbatim as a URI string, never as a
      // template variable or path segment: it embeds a "?sig=" HMAC that must stay a real query
      // separator — percent-encoding the '?' makes Meta see an empty sig ("HMAC check failed").
      String uploadBody = client.post()
          .uri("/" + apiVersion + "/" + sessionId)
          .headers(headers -> {
            headers.set("Authorization", "OAuth " + accessToken);
            headers.set("file_offset", "0");
          })
          .contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM)
          .body(bytes)
          .retrieve()
          .body(String.class);
      String handle = text(readTree(uploadBody), "h");
      if (handle == null || handle.isBlank()) {
        throw new IllegalStateException("Meta upload returned no asset handle");
      }
      log.info("[waba-template] header image uploaded bytes={} type={}", bytes.length, mimeType);
      return handle;
    } catch (RestClientResponseException ex) {
      throw graphError("header-image upload", appId, ex);
    }
  }

  private List<Map<String, Object>> componentsPayload(List<Component> components) {
    if (components == null || components.isEmpty()) {
      throw new IllegalArgumentException("template must have at least one component (BODY)");
    }
    List<Map<String, Object>> out = new ArrayList<>(components.size());
    for (Component c : components) {
      Map<String, Object> node = new LinkedHashMap<>();
      String type = requireNonBlank(c.type(), "component.type");
      node.put("type", type);
      if (c.format() != null && !c.format().isBlank()) {
        node.put("format", c.format());
      }
      if (c.text() != null && !c.text().isBlank()) {
        node.put("text", c.text());
      }
      if (c.example() != null && !c.example().isEmpty()) {
        // BODY example is an array-of-arrays (one row of values); HEADER text example is a flat
        // array; an IMAGE header's example is the resumable-upload asset handle.
        if ("BODY".equalsIgnoreCase(type)) {
          node.put("example", Map.of("body_text", List.of(c.example())));
        } else if ("HEADER".equalsIgnoreCase(type) && "IMAGE".equalsIgnoreCase(c.format())) {
          node.put("example", Map.of("header_handle", c.example()));
        } else if ("HEADER".equalsIgnoreCase(type)) {
          node.put("example", Map.of("header_text", c.example()));
        }
      }
      out.add(node);
    }
    return out;
  }

  /** Meta's fixed shape for an Authentication template: no body text (Meta writes it), the code
   *  validity in the footer, and one copy-code button. */
  private List<Map<String, Object>> authenticationComponents(Authentication auth) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("type", "BODY");
    body.put("add_security_recommendation", auth.securityRecommendation());
    Map<String, Object> footer = new LinkedHashMap<>();
    footer.put("type", "FOOTER");
    footer.put("code_expiration_minutes", auth.codeExpirationMinutes());
    Map<String, Object> button = new LinkedHashMap<>();
    button.put("type", "OTP");
    button.put("otp_type", "COPY_CODE");
    button.put("text", requireNonBlank(auth.buttonText(), "button text"));
    Map<String, Object> buttons = new LinkedHashMap<>();
    buttons.put("type", "BUTTONS");
    buttons.put("buttons", List.of(button));
    return new ArrayList<>(List.of(body, footer, buttons));
  }

  /** Builds the {@code BUTTONS} component from quick-reply labels, or null when there are none.
   *  Quick-reply buttons carry only a label at creation time; the per-tap payload is supplied at
   *  send time, so it is intentionally absent here. */
  private Map<String, Object> buttonsPayload(List<String> quickReplyButtons) {
    if (quickReplyButtons == null || quickReplyButtons.isEmpty()) {
      return null;
    }
    List<Map<String, Object>> buttons = new ArrayList<>(quickReplyButtons.size());
    for (String label : quickReplyButtons) {
      buttons.add(Map.of("type", "QUICK_REPLY", "text", requireNonBlank(label, "button label")));
    }
    Map<String, Object> node = new LinkedHashMap<>();
    node.put("type", "BUTTONS");
    node.put("buttons", buttons);
    return node;
  }

  /** Surfaces Meta's error message to the caller as a 400 (mapped from IllegalArgumentException),
   *  so the dashboard shows <em>why</em> a template was rejected (duplicate name, invalid body, …). */
  private IllegalArgumentException graphError(String op, String wabaId, RestClientResponseException ex) {
    String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
    log.warn("[waba-template] {} failed waba={} httpStatus={} body={}",
        op, wabaId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
    return new IllegalArgumentException(
        message == null ? "WhatsApp template " + op + " failed" : message);
  }

  private String extractGraphErrorMessage(String body) {
    if (body == null || body.isBlank()) return null;
    try {
      JsonNode error = mapper.readTree(body).get("error");
      if (error == null) return null;
      JsonNode userTitle = error.get("error_user_msg");
      if (userTitle != null && !userTitle.asText().isBlank()) return userTitle.asText();
      JsonNode msg = error.get("message");
      return msg == null ? null : msg.asText();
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

  private static final String WHATSAPP_OTP_URL_PREFIX = "https://www.whatsapp.com/otp/code/?";

  /** Matches a template variable, either positional ({@code {{1}}}) or named ({@code {{name}}}). */
  private static final java.util.regex.Pattern PLACEHOLDER =
      java.util.regex.Pattern.compile("\\{\\{\\s*([^}]+?)\\s*}}");

  /** Maps a Graph template node to a summary, parsing its HEADER/BODY components so the composer
   *  knows exactly how many variables (if any) each part takes. */
  private TemplateSummary toSummary(JsonNode t) {
    int headerParams = 0;
    int bodyParams = 0;
    String bodyText = null;
    String headerText = null;
    String headerFormat = null;
    String footerText = null;
    List<String> bodyExamples = new ArrayList<>();
    List<String> quickReplyButtons = new ArrayList<>();
    boolean otpButton = false;
    boolean incompletePreview = false;
    JsonNode components = t.path("components");
    if (components.isArray()) {
      for (JsonNode c : components) {
        String type = text(c, "type");
        String format = text(c, "format");
        String compText = text(c, "text");
        if ("HEADER".equalsIgnoreCase(type) && "TEXT".equalsIgnoreCase(format)) {
          headerParams = countPlaceholders(compText);
          headerText = compText;
          headerFormat = "TEXT";
        } else if ("HEADER".equalsIgnoreCase(type)) {
          headerFormat = format == null ? "UNKNOWN" : format;
        } else if ("BODY".equalsIgnoreCase(type)) {
          bodyParams = countPlaceholders(compText);
          bodyText = compText;
          JsonNode row = c.path("example").path("body_text");
          if (row.isArray() && row.size() > 0 && row.get(0).isArray()) {
            for (JsonNode v : row.get(0)) {
              bodyExamples.add(v.asText());
            }
          }
        } else if ("FOOTER".equalsIgnoreCase(type)) {
          footerText = compText;
        } else if ("BUTTONS".equalsIgnoreCase(type)) {
          JsonNode buttons = c.path("buttons");
          if (buttons.isArray()) {
            for (JsonNode b : buttons) {
              if ("QUICK_REPLY".equalsIgnoreCase(text(b, "type"))) {
                quickReplyButtons.add(firstNonBlank(text(b, "text"), ""));
              } else if (isOneTimeCodeButton(b)) {
                otpButton = true;
              } else {
                incompletePreview = true;
              }
            }
          } else {
            incompletePreview = true;
          }
        } else {
          incompletePreview = true;
        }
      }
    }
    if (otpButton && bodyParams == 0) {
      // An Authentication body is fixed by Meta and always holds exactly the code ("{{1}} es tu
      // código…"); do not depend on the API echoing its text back.
      bodyParams = 1;
    }
    int unsubscribeIndex = -1;
    for (int i = 0; i < quickReplyButtons.size(); i++) {
      if (MarketingOptOutKeywords.isUnsubscribeButtonLabel(quickReplyButtons.get(i))) {
        unsubscribeIndex = i;
        break;
      }
    }
    return new TemplateSummary(
        text(t, "id"), text(t, "name"), text(t, "status"), text(t, "category"),
        text(t, "language"), headerParams, bodyParams, bodyText, quickReplyButtons, unsubscribeIndex,
        headerText, footerText, bodyExamples, headerFormat, otpButton, incompletePreview);
  }

  /** Meta creates an Authentication template's code button as {@code type: OTP} but lists it back as
   *  {@code type: URL} pointing at WhatsApp's own one-time-code link ({@code
   *  https://www.whatsapp.com/otp/code/?otp_type=COPY_CODE&…&code=otp{{1}}}); accept both shapes. */
  private static boolean isOneTimeCodeButton(JsonNode button) {
    String type = text(button, "type");
    if ("OTP".equalsIgnoreCase(type)) return true;
    String url = text(button, "url");
    return "URL".equalsIgnoreCase(type) && url != null && url.startsWith(WHATSAPP_OTP_URL_PREFIX);
  }

  /** Number of distinct variable placeholders in a component's text (0 when none/blank). */
  private static int countPlaceholders(String text) {
    if (text == null || text.isBlank()) return 0;
    java.util.Set<String> tokens = new java.util.HashSet<>();
    java.util.regex.Matcher m = PLACEHOLDER.matcher(text);
    while (m.find()) {
      tokens.add(m.group(1));
    }
    return tokens.size();
  }

  private static String text(JsonNode node, String field) {
    JsonNode v = node.get(field);
    return v == null || v.isNull() ? null : v.asText();
  }

  private static String firstNonBlank(String a, String b) {
    return (a != null && !a.isBlank()) ? a : b;
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
