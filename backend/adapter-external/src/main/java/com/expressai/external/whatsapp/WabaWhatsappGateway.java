package com.expressai.external.whatsapp;

import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.FlowMessage;
import com.expressai.application.port.out.WhatsappGateway.ListMessage;
import com.expressai.application.port.out.WhatsappGateway.ListRow;
import com.expressai.application.port.out.WhatsappGateway.ListSection;
import com.expressai.application.port.out.WhatsappGateway.ProductListMessage;
import com.expressai.application.port.out.WhatsappGateway.ProductListSection;
import com.expressai.application.port.out.WhatsappGateway.ProductMessage;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.valuetype.WhatsappJid;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Adapter against Meta's WhatsApp Business Cloud API (Graph API).
 *
 *  <p>Send text: {@code POST /{version}/{phone-number-id}/messages} with
 *  {@code Authorization: Bearer <access-token>} and a {@code messaging_product: "whatsapp"}
 *  body. Media fetching is two hops — first {@code GET /{version}/{media-id}} returns a
 *  short-lived {@code lookaside.fbsbx.com} URL, then the bytes are downloaded from that URL
 *  with the same Bearer token. */
@Component
public class WabaWhatsappGateway implements WhatsappGateway {

  private final RestClient graphClient;
  private final RestClient mediaDownloader;
  private final String apiVersion;

  public WabaWhatsappGateway(
      RestClient wabaGraphRestClient,
      RestClient wabaMediaRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion) {
    this.graphClient = wabaGraphRestClient;
    this.mediaDownloader = wabaMediaRestClient;
    this.apiVersion = apiVersion;
  }

  @Override
  public String sendText(String phoneNumberId, WhatsappJid to, String text) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "text");
    payload.put("text", Map.of("body", text));
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendProductList(String phoneNumberId, WhatsappJid to, ProductListMessage message) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "interactive");
    payload.put("interactive", buildProductListInteractive(message));
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendProduct(String phoneNumberId, WhatsappJid to, ProductMessage message) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "interactive");
    payload.put("interactive", buildProductInteractive(message));
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendFlow(String phoneNumberId, WhatsappJid to, FlowMessage message) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "interactive");
    payload.put("interactive", buildFlowInteractive(message));
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendReplyButtons(String phoneNumberId, WhatsappJid to, String body,
      List<ReplyButton> buttons) {
    requireNonBlank(body, "body");
    if (body.codePointCount(0, body.length()) > BUTTON_BODY_LIMIT) {
      throw new IllegalArgumentException("button body exceeds 1024 characters");
    }
    if (buttons == null || buttons.isEmpty() || buttons.size() > 3) {
      throw new IllegalArgumentException("expected one to three reply buttons");
    }
    List<Map<String, Object>> replies = new ArrayList<>();
    for (ReplyButton button : buttons) {
      requireNonBlank(button.id(), "id");
      String title = button.title();
      requireNonBlank(title, "title");
      if (title.codePointCount(0, title.length()) > 20) {
        throw new IllegalArgumentException("button title exceeds 20 characters");
      }
      replies.add(Map.of("type", "reply", "reply", Map.of("id", button.id(), "title", title)));
    }
    return send(phoneNumberId, Map.of(
        "messaging_product", "whatsapp", "to", recipientWaId(to), "type", "interactive",
        "interactive", Map.of("type", "button", "body", Map.of("text", body),
            "action", Map.of("buttons", replies))));
  }

  @Override
  public String sendInteractiveList(String phoneNumberId, WhatsappJid to, ListMessage message) {
    Objects.requireNonNull(message, "message");
    requireNonBlank(message.bodyText(), "bodyText");
    requireNonBlank(message.buttonText(), "buttonText");
    if (message.sections() == null || message.sections().isEmpty()) {
      throw new IllegalArgumentException("sections must not be empty");
    }

    Map<String, Object> interactive = new LinkedHashMap<>();
    interactive.put("type", "list");
    if (hasText(message.headerText())) {
      interactive.put("header", Map.of("type", "text", "text", message.headerText()));
    }
    interactive.put("body", Map.of("text", message.bodyText()));
    if (hasText(message.footerText())) {
      interactive.put("footer", Map.of("text", message.footerText()));
    }
    List<Map<String, Object>> sections = new ArrayList<>();
    for (ListSection section : message.sections()) {
      List<Map<String, Object>> rows = new ArrayList<>();
      for (ListRow row : section.rows()) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", row.id());
        r.put("title", row.title());
        if (hasText(row.description())) {
          r.put("description", row.description());
        }
        rows.add(r);
      }
      Map<String, Object> s = new LinkedHashMap<>();
      if (hasText(section.title())) {
        s.put("title", section.title());
      }
      s.put("rows", rows);
      sections.add(s);
    }
    interactive.put("action", Map.of("button", message.buttonText(), "sections", sections));

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "interactive");
    payload.put("interactive", interactive);
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendTemplate(String phoneNumberId, WhatsappJid to, TemplateMessage message) {
    Objects.requireNonNull(message, "message");
    requireNonBlank(message.name(), "template name");
    requireNonBlank(message.languageCode(), "template languageCode");

    Map<String, Object> template = new LinkedHashMap<>();
    template.put("name", message.name());
    template.put("language", Map.of("code", message.languageCode()));
    List<Map<String, Object>> components = new ArrayList<>();
    if (hasText(message.headerImageMediaId())) {
      // An IMAGE header takes exactly one image parameter referencing pre-uploaded media.
      components.add(Map.of(
          "type", "header",
          "parameters", List.of(Map.of(
              "type", "image",
              "image", Map.of("id", message.headerImageMediaId())))));
    } else {
      addComponentIfPresent(components, "header", message.headerParams());
    }
    addComponentIfPresent(components, "body", message.bodyParams());
    addQuickReplyButtons(components, message.quickReplyPayloads());
    addTextButtons(components, message.buttonParams());
    if (!components.isEmpty()) {
      template.put("components", components);
    }

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", "template");
    payload.put("template", template);
    return send(phoneNumberId, payload);
  }

  @Override
  public String sendTemplateClassified(
      String phoneNumberId, WhatsappJid to, TemplateMessage message) {
    try {
      return sendTemplate(phoneNumberId, to, message);
    } catch (RestClientResponseException e) {
      throw new WhatsappSendException(
          e.getStatusCode().value(), metaErrorCode(e.getResponseBodyAsString()),
          "WhatsApp send failed (HTTP " + e.getStatusCode().value() + ")", e);
    } catch (ResourceAccessException e) {
      throw new WhatsappSendException(0, null, "WhatsApp send failed (transport)", e);
    }
  }

  private static final java.util.regex.Pattern META_CODE =
      java.util.regex.Pattern.compile("\"code\"\\s*:\\s*(\\d+)");

  /** The Graph error code out of {@code {"error":{"code":131026,…}}}, or null. */
  static Integer metaErrorCode(String body) {
    if (body == null) {
      return null;
    }
    java.util.regex.Matcher matcher = META_CODE.matcher(body);
    return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
  }

  private static void addComponentIfPresent(
      List<Map<String, Object>> components, String type, List<String> params) {
    if (params == null || params.isEmpty()) {
      return;
    }
    List<Map<String, Object>> parameters = params.stream()
        .map(value -> Map.<String, Object>of("type", "text", "text", value))
        .toList();
    components.add(Map.of("type", type, "parameters", parameters));
  }

  /** Appends one {@code button}/{@code quick_reply} component per non-blank payload, carrying the
   *  custom payload WhatsApp echoes back on tap (instead of the button label). Index is positional:
   *  payload at list position {@code i} targets the template's button index {@code i}. */
  private static void addQuickReplyButtons(
      List<Map<String, Object>> components, List<String> payloads) {
    if (payloads == null) {
      return;
    }
    for (int i = 0; i < payloads.size(); i++) {
      String payload = payloads.get(i);
      if (payload == null || payload.isBlank()) {
        continue;
      }
      components.add(Map.of(
          "type", "button",
          "sub_type", "quick_reply",
          "index", String.valueOf(i),
          "parameters", List.of(Map.of("type", "payload", "payload", payload))));
    }
  }

  /** Appends one {@code button}/{@code url} component per non-blank parameter. This is how Meta
   *  takes the one-time code of an Authentication template's copy-code button: the same code that
   *  fills the body, as a single text parameter on button index {@code i}. */
  private static void addTextButtons(List<Map<String, Object>> components, List<String> params) {
    if (params == null) {
      return;
    }
    for (int i = 0; i < params.size(); i++) {
      String value = params.get(i);
      if (value == null || value.isBlank()) {
        continue;
      }
      components.add(Map.of(
          "type", "button",
          "sub_type", "url",
          "index", String.valueOf(i),
          "parameters", List.of(Map.of("type", "text", "text", value))));
    }
  }

  @Override
  public AudioMedia fetchAudioMedia(String phoneNumberId, String mediaId) {
    MediaDownload media = fetchMedia(phoneNumberId, mediaId);
    String base64 =
        media.bytes() == null ? null : Base64.getEncoder().encodeToString(media.bytes());
    return new AudioMedia(base64, media.mimetype());
  }

  @Override
  public MediaDownload fetchMedia(String phoneNumberId, String mediaId) {
    MediaInfo info = graphClient.get()
        .uri("/{version}/{mediaId}", apiVersion, mediaId)
        .retrieve()
        .body(MediaInfo.class);
    if (info == null || info.url == null) {
      throw new IllegalStateException("WABA media url not available for media_id=" + mediaId);
    }
    byte[] bytes = mediaDownloader.get()
        .uri(info.url)
        .retrieve()
        .body(byte[].class);
    return new MediaDownload(bytes, info.mime_type);
  }

  @Override
  public String uploadMedia(String phoneNumberId, byte[] bytes, String mimeType, String filename) {
    Objects.requireNonNull(bytes, "bytes");
    requireNonBlank(mimeType, "mimeType");
    ByteArrayResource file = new ByteArrayResource(bytes) {
      @Override
      public String getFilename() {
        return (filename == null || filename.isBlank()) ? "upload" : filename;
      }
    };
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("messaging_product", "whatsapp");
    form.add("type", mimeType);
    form.add("file", file);
    UploadResponse response = graphClient.post()
        .uri("/{version}/{phoneNumberId}/media", apiVersion, phoneNumberId)
        .contentType(MediaType.MULTIPART_FORM_DATA)
        .body(form)
        .retrieve()
        .body(UploadResponse.class);
    if (response == null || response.id == null || response.id.isBlank()) {
      throw new IllegalStateException("WABA media upload returned no id");
    }
    return response.id;
  }

  @Override
  public String sendImage(String phoneNumberId, WhatsappJid to, String mediaId, String caption) {
    return sendMediaMessage(phoneNumberId, to, "image", mediaId, caption, null);
  }

  @Override
  public String sendDocument(
      String phoneNumberId, WhatsappJid to, String mediaId, String caption, String filename) {
    return sendMediaMessage(phoneNumberId, to, "document", mediaId, caption, filename);
  }

  private String sendMediaMessage(
      String phoneNumberId, WhatsappJid to, String type, String mediaId, String caption,
      String filename) {
    requireNonBlank(mediaId, "mediaId");
    Map<String, Object> media = new LinkedHashMap<>();
    media.put("id", mediaId);
    if (hasText(caption)) {
      media.put("caption", caption);
    }
    if (hasText(filename)) {
      media.put("filename", filename);
    }
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("messaging_product", "whatsapp");
    payload.put("to", recipientWaId(to));
    payload.put("type", type);
    payload.put(type, media);
    return send(phoneNumberId, payload);
  }

  private String send(String phoneNumberId, Map<String, Object> payload) {
    SendResponse response = graphClient.post()
        .uri("/{version}/{phoneNumberId}/messages", apiVersion, phoneNumberId)
        .body(payload)
        .retrieve()
        .body(SendResponse.class);
    if (response == null || response.messages == null || response.messages.isEmpty()) {
      return null;
    }
    return response.messages.get(0).id;
  }

  private Map<String, Object> buildProductListInteractive(ProductListMessage message) {
    Objects.requireNonNull(message, "message");
    requireNonBlank(message.catalogId(), "catalogId");
    requireNonBlank(message.bodyText(), "bodyText");
    List<ProductListSection> sections = Objects.requireNonNull(message.sections(), "sections");
    if (sections.isEmpty()) {
      throw new IllegalArgumentException("sections must not be empty");
    }

    Map<String, Object> interactive = new LinkedHashMap<>();
    interactive.put("type", "product_list");
    if (hasText(message.headerText())) {
      interactive.put("header", Map.of("type", "text", "text", message.headerText()));
    }
    interactive.put("body", Map.of("text", message.bodyText()));
    if (hasText(message.footerText())) {
      interactive.put("footer", Map.of("text", message.footerText()));
    }
    interactive.put("action", Map.of(
        "catalog_id", message.catalogId(),
        "sections", sections.stream().map(this::buildSectionPayload).toList()));
    return interactive;
  }

  private Map<String, Object> buildFlowInteractive(FlowMessage message) {
    Objects.requireNonNull(message, "message");
    requireNonBlank(message.flowId(), "flowId");
    requireNonBlank(message.bodyText(), "bodyText");
    requireNonBlank(message.ctaText(), "ctaText");
    requireNonBlank(message.screen(), "screen");

    Map<String, Object> parameters = new LinkedHashMap<>();
    parameters.put("flow_message_version", "3");
    if (hasText(message.flowToken())) {
      parameters.put("flow_token", message.flowToken());
    }
    parameters.put("flow_id", message.flowId());
    parameters.put("flow_cta", message.ctaText());
    parameters.put("flow_action", "navigate");
    parameters.put("flow_action_payload", Map.of("screen", message.screen()));

    Map<String, Object> interactive = new LinkedHashMap<>();
    interactive.put("type", "flow");
    if (hasText(message.headerText())) {
      interactive.put("header", Map.of("type", "text", "text", message.headerText()));
    }
    interactive.put("body", Map.of("text", message.bodyText()));
    if (hasText(message.footerText())) {
      interactive.put("footer", Map.of("text", message.footerText()));
    }
    interactive.put("action", Map.of("name", "flow", "parameters", parameters));
    return interactive;
  }

  private Map<String, Object> buildProductInteractive(ProductMessage message) {
    Objects.requireNonNull(message, "message");
    requireNonBlank(message.catalogId(), "catalogId");
    requireNonBlank(message.bodyText(), "bodyText");
    requireNonBlank(message.productRetailerId(), "productRetailerId");

    Map<String, Object> interactive = new LinkedHashMap<>();
    interactive.put("type", "product");
    interactive.put("body", Map.of("text", message.bodyText()));
    if (hasText(message.footerText())) {
      interactive.put("footer", Map.of("text", message.footerText()));
    }
    interactive.put("action", Map.of(
        "catalog_id", message.catalogId(),
        "product_retailer_id", message.productRetailerId()));
    return interactive;
  }

  private Map<String, Object> buildSectionPayload(ProductListSection section) {
    Objects.requireNonNull(section, "section");
    requireNonBlank(section.title(), "title");
    List<String> retailerIds = Objects.requireNonNull(section.productRetailerIds(), "productRetailerIds");
    if (retailerIds.isEmpty()) {
      throw new IllegalArgumentException("productRetailerIds must not be empty");
    }
    return Map.of(
        "title", section.title(),
        "product_items", retailerIds.stream()
            .map(id -> Map.of("product_retailer_id", requireNonBlank(id, "productRetailerId")))
            .toList());
  }

  private String recipientWaId(WhatsappJid to) {
    return Objects.requireNonNull(to, "to").toE164().value().replaceFirst("^\\+", "");
  }

  private static boolean hasText(String value) {
    return value != null && !value.isBlank();
  }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }

  // ── Wire-format records ─────────────────────────────────────────────────────

  record SendResponse(List<SentMessage> messages) {}

  record SentMessage(String id) {}

  /** Field name {@code mime_type} matches Graph API's snake_case payload. */
  record MediaInfo(String url, String mime_type, Long file_size) {}

  @Override
  public MediaDownload fetchOwnerMedia(String phoneNumberId, String mediaId,
      String expectedMime, int maxBytes) {
    if (maxBytes < 1 || maxBytes > 10 * 1024 * 1024) throw new IllegalArgumentException();
    MediaInfo info = graphClient.get()
        .uri("/{version}/{mediaId}?phone_number_id={phone}", apiVersion, mediaId, phoneNumberId)
        .retrieve().body(MediaInfo.class);
    if (info == null || info.url == null || !expectedMime.equals(info.mime_type)
        || info.file_size == null || info.file_size < 1 || info.file_size > maxBytes) {
      throw new IllegalArgumentException();
    }
    return mediaDownloader.get().uri(info.url).exchange((request, response) -> {
      var type = response.getHeaders().getContentType();
      long length = response.getHeaders().getContentLength();
      if (!response.getStatusCode().is2xxSuccessful() || type == null
          || !MediaType.parseMediaType(expectedMime).includes(type)
          || (length >= 0 && length != info.file_size)) throw new IllegalArgumentException();
      byte[] bytes = response.getBody().readNBytes(info.file_size.intValue() + 1);
      if (bytes.length != info.file_size) throw new IllegalArgumentException();
      return new MediaDownload(bytes, expectedMime);
    });
  }

  record UploadResponse(String id) {}
}
