package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.VoicemailProvisioningException;
import com.expressai.application.port.out.WhatsappCallingGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Meta Cloud API calling settings — voicemail and the call button. Every detail of the upload is a trap
 * documented from live probing in {@code docs/self-hosting/voice.md} ("Configuring
 * voicemail"):
 *
 * <ul>
 *   <li>{@code use_case} must be UPPERCASE {@code CALL_VOICEMAIL_ANNOUNCEMENT} — Meta's docs say
 *       lowercase, which is rejected with "Failed to parse the request body parameters".</li>
 *   <li>It must be a <b>form field</b>: as a query parameter it is silently ignored, the upload
 *       yields an ordinary 30-day media id, and the announcement expires a month later.</li>
 *   <li>No {@code type} form field next to it — that reproduces the same parse error. The part's
 *       own {@code Content-Type: audio/ogg} is what carries the type.</li>
 * </ul>
 *
 * <p>Each settings POST carries only the fields it owns; Meta merges per top-level calling field
 * (proven by a live before/after diff, 2026-08-06), so the voicemail POST leaves status / sip /
 * call_hours / audio alone and the calling POSTs leave voicemail alone.
 *
 * <p>The enable payload is the one verified on 2026-08-05 (runbook, "The exact payload that
 * works"); every field is load-bearing: Meta defaults to DTLS and Opus-only, and LiveKit's SIP
 * stack speaks SDES and negotiates G.711, so dropping either kills the call. Call hours are
 * ENABLED and open every day {@code 0001}–{@code 2359}: {@code status DISABLED} means NO calls
 * at all, and {@code 0000} as an open time is rejected (both found by testing, 2026-08-06).
 */
@Component
public class WabaCallingGateway implements WhatsappCallingGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaCallingGateway.class);
  private static final String USE_CASE = "CALL_VOICEMAIL_ANNOUNCEMENT";
  private static final String FILENAME = "voicemail.ogg";
  private static final List<String> DAYS = List.of(
      "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");

  private final RestClient client;
  private final String apiVersion;
  private final ObjectMapper mapper;
  private final String sipHostname;
  private final int sipPort;

  /** Its own Graph version, not the shared {@code expressai.whatsapp.waba.api-version}: the
   *  calling settings and the {@code use_case} upload were only ever proven on v23.0 (2026-08-06),
   *  and the shared default is older and unset in prod. */
  public WabaCallingGateway(
      RestClient wabaGraphRestClient,
      @Value("${expressai.voice.voicemail.graph-api-version:v23.0}") String apiVersion,
      ObjectMapper mapper,
      @Value("${expressai.voice.sip.hostname:}") String sipHostname,
      @Value("${expressai.voice.sip.port:5061}") int sipPort) {
    this.client = Objects.requireNonNull(wabaGraphRestClient, "wabaGraphRestClient");
    this.apiVersion = Objects.requireNonNull(apiVersion, "apiVersion");
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    this.sipHostname = Objects.requireNonNull(sipHostname, "sipHostname");
    this.sipPort = sipPort;
  }

  @Override
  public String uploadVoicemailAnnouncement(String phoneNumberId, byte[] oggOpus) {
    Objects.requireNonNull(oggOpus, "oggOpus");
    ByteArrayResource file = new ByteArrayResource(oggOpus) {
      @Override
      public String getFilename() {
        return FILENAME;
      }
    };
    HttpHeaders fileHeaders = new HttpHeaders();
    fileHeaders.setContentType(MediaType.parseMediaType("audio/ogg"));
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("messaging_product", "whatsapp");
    form.add("use_case", USE_CASE);
    form.add("file", new HttpEntity<>(file, fileHeaders));
    String body;
    try {
      body = client.post()
          .uri("/{version}/{phoneNumberId}/media", apiVersion, phoneNumberId)
          .contentType(MediaType.MULTIPART_FORM_DATA)
          .body(form)
          .retrieve()
          .body(String.class);
    } catch (RestClientResponseException ex) {
      throw graphError("voicemail announcement upload", phoneNumberId, ex);
    } catch (ResourceAccessException ex) {
      throw transportError("voicemail announcement upload", phoneNumberId, ex);
    }
    String mediaId = text(readTree(body), "id");
    if (mediaId == null || mediaId.isBlank()) {
      throw new VoicemailProvisioningException("Meta media upload returned no media id");
    }
    log.info("[waba-calling] uploaded voicemail announcement phoneNumberId={} mediaId={} bytes={}",
        phoneNumberId, mediaId, oggOpus.length);
    return mediaId;
  }

  @Override
  public void enableVoicemail(String phoneNumberId, String mediaId, int timeoutSeconds) {
    Map<String, Object> payload = Map.of("calling", Map.of("voicemail", Map.of(
        "status", "ENABLED",
        "triggers", List.of("REJECT", "TIMEOUT"),
        "audio", Map.of("default", Map.of(
            "announcement_media_id", mediaId,
            "timeout_seconds", timeoutSeconds)))));
    postSettings("voicemail settings update", phoneNumberId, payload);
    log.info("[waba-calling] voicemail enabled phoneNumberId={} mediaId={} timeoutSeconds={}",
        phoneNumberId, mediaId, timeoutSeconds);
  }

  @Override
  public void enableCalling(String phoneNumberId, String timezoneId) {
    Objects.requireNonNull(timezoneId, "timezoneId");
    if (sipHostname.isBlank()) {
      // No LiveKit SIP endpoint configured: Meta would be pointed at nothing, so change nothing.
      throw new VoicemailProvisioningException(
          "Voice calls are not available on this instance (no SIP endpoint configured)");
    }
    List<Map<String, Object>> openAllDay = DAYS.stream()
        .map(day -> Map.<String, Object>of(
            "day_of_week", day, "open_time", "0001", "close_time", "2359"))
        .toList();
    Map<String, Object> callingBlock = Map.of(
        "status", "ENABLED",
        "call_icon_visibility", "DEFAULT",
        "srtp_key_exchange_protocol", "SDES",
        "audio", Map.of("additional_codecs", List.of("PCMA", "PCMU")),
        "sip", Map.of(
            "status", "ENABLED",
            "servers", List.of(Map.of("hostname", sipHostname, "port", String.valueOf(sipPort)))),
        "call_hours", Map.of(
            "status", "ENABLED",
            "timezone_id", timezoneId,
            "weekly_operating_hours", openAllDay));
    postSettings("calling settings update", phoneNumberId, Map.of("calling", callingBlock));
    log.info("[waba-calling] calling enabled phoneNumberId={} sip={}:{} timezone={}",
        phoneNumberId, sipHostname, sipPort, timezoneId);
  }

  @Override
  public void disableCalling(String phoneNumberId) {
    postSettings("calling settings update", phoneNumberId,
        Map.of("calling", Map.of("status", "DISABLED")));
    log.info("[waba-calling] calling disabled phoneNumberId={}", phoneNumberId);
  }

  private void postSettings(String op, String phoneNumberId, Map<String, Object> payload) {
    try {
      client.post()
          .uri("/{version}/{phoneNumberId}/settings", apiVersion, phoneNumberId)
          .contentType(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .toBodilessEntity();
    } catch (RestClientResponseException ex) {
      throw graphError(op, phoneNumberId, ex);
    } catch (ResourceAccessException ex) {
      throw transportError(op, phoneNumberId, ex);
    }
  }

  /** Timeouts, DNS failures and resets: the owner's pill gets a short sentence, the log gets
   *  the Spring detail. */
  private VoicemailProvisioningException transportError(
      String op, String phoneNumberId, ResourceAccessException ex) {
    log.warn("[waba-calling] {} transport failure phoneNumberId={}: {}",
        op, phoneNumberId, ex.getMessage());
    return new VoicemailProvisioningException("Meta did not respond in time", ex);
  }

  private VoicemailProvisioningException graphError(
      String op, String phoneNumberId, RestClientResponseException ex) {
    String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
    log.warn("[waba-calling] {} failed phoneNumberId={} httpStatus={} body={}",
        op, phoneNumberId, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
    return new VoicemailProvisioningException(
        message == null ? "WhatsApp " + op + " failed (HTTP " + ex.getStatusCode().value() + ")"
            : message,
        ex);
  }

  private String extractGraphErrorMessage(String body) {
    JsonNode error = readTree(body).get("error");
    if (error == null) {
      return null;
    }
    String userMsg = text(error, "error_user_msg");
    if (userMsg != null && !userMsg.isBlank()) {
      return userMsg;
    }
    return text(error, "message");
  }

  private JsonNode readTree(String body) {
    if (body == null || body.isBlank()) {
      return mapper.createObjectNode();
    }
    try {
      return mapper.readTree(body);
    } catch (Exception ex) {
      return mapper.createObjectNode();
    }
  }

  private static String text(JsonNode node, String field) {
    JsonNode v = node.get(field);
    return v == null || v.isNull() ? null : v.asText();
  }
}
