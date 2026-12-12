package com.expressai.web.webhook;

import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase;
import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase.Command;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Receives webhooks from the Instagram Messaging API. Same GET-verify + signed-POST contract as
 *  {@link WabaWebhookController}, but the payload is Messenger-shaped ({@code object:"instagram"},
 *  {@code entry[].messaging[]} with Instagram-scoped sender/recipient ids) rather than WhatsApp's
 *  {@code entry[].changes[]} — and the HMAC key is the Instagram App secret, not the Meta app
 *  secret. */
@RestController
@RequestMapping("/api/webhooks/instagram")
public class InstagramWebhookController {

  private static final Logger log = LoggerFactory.getLogger(InstagramWebhookController.class);
  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final String SIGNATURE_PREFIX = "sha256=";

  private final IngestIncomingInstagramMessageUseCase ingest;
  private final ObjectMapper objectMapper;
  private final String verifyToken;
  private final byte[] appSecret;

  public InstagramWebhookController(
      IngestIncomingInstagramMessageUseCase ingest,
      ObjectMapper objectMapper,
      @Value("${expressai.instagram.verify-token:}") String verifyToken,
      @Value("${expressai.instagram.app-secret:}") String appSecret) {
    this.ingest = ingest;
    this.objectMapper = objectMapper;
    this.verifyToken = verifyToken;
    this.appSecret = appSecret.getBytes(StandardCharsets.UTF_8);
  }

  @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
  public ResponseEntity<String> verify(
      @RequestParam(value = "hub.mode", required = false) String mode,
      @RequestParam(value = "hub.verify_token", required = false) String token,
      @RequestParam(value = "hub.challenge", required = false) String challenge) {
    if ("subscribe".equals(mode)
        && token != null
        && !verifyToken.isBlank()
        && MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8),
            verifyToken.getBytes(StandardCharsets.UTF_8))) {
      return ResponseEntity.ok(challenge == null ? "" : challenge);
    }
    return ResponseEntity.status(403).body("");
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public Map<String, Boolean> handle(
      @RequestHeader(value = "X-Hub-Signature-256", required = false) String signatureHeader,
      @RequestBody String rawBody,
      HttpServletResponse response) {
    if (!verifySignature(signatureHeader, rawBody)) {
      response.setStatus(401);
      return Map.of("ok", false);
    }
    try {
      Envelope envelope = objectMapper.readValue(rawBody, Envelope.class);
      dispatch(envelope);
    } catch (RuntimeException | IOException e) {
      // Always return 200 so Meta does not retry indefinitely; we log the failure and move on.
      log.warn("[Instagram Webhook] failed to dispatch payload", e);
    }
    return Map.of("ok", true);
  }

  private void dispatch(Envelope envelope) {
    if (envelope == null || !"instagram".equals(envelope.object) || envelope.entry == null) {
      return;
    }
    for (Entry entry : envelope.entry) {
      if (entry == null || entry.messaging == null) continue;
      for (MessagingEvent event : entry.messaging) {
        if (event == null || event.message == null) continue;
        handleSingle(event);
      }
    }
  }

  private void handleSingle(MessagingEvent event) {
    // Echoes are our own outbound messages mirrored back — the ingest dedup would drop the ones
    // we sent, but skipping here also covers sends from the Instagram app itself.
    if (event.message.is_echo || event.sender == null || event.sender.id == null
        || event.recipient == null || event.recipient.id == null) {
      return;
    }
    // Non-text messages (attachments, reactions, story replies) ride with text == null; the
    // ingest service records a placeholder bubble without an AI reply.
    try {
      IngestIncomingInstagramMessageUseCase.IngestResult result = ingest.ingest(new Command(
          event.recipient.id, event.message.mid, event.sender.id, event.message.text));
      if (result == IngestIncomingInstagramMessageUseCase.IngestResult.IGNORED_NO_BOT) {
        // Loud on purpose: a silently-dropped webhook cost hours of debugging once (the stored
        // routing key was the app-scoped id while Meta addresses the professional id).
        log.warn("[Instagram Webhook] no bot bound to recipient id {} (mid={})",
            event.recipient.id, event.message.mid);
      }
    } catch (RuntimeException e) {
      log.warn("[Instagram Webhook] ingest failed for {}", event.message.mid, e);
    }
  }

  // ── Signature verification ──────────────────────────────────────────────────

  private boolean verifySignature(String signatureHeader, String rawBody) {
    if (appSecret.length == 0
        || signatureHeader == null
        || !signatureHeader.startsWith(SIGNATURE_PREFIX)) {
      return false;
    }
    String hex = signatureHeader.substring(SIGNATURE_PREFIX.length());
    byte[] expected;
    try {
      expected = HexFormat.of().parseHex(hex);
    } catch (IllegalArgumentException e) {
      return false;
    }
    byte[] actual = hmacSha256(rawBody.getBytes(StandardCharsets.UTF_8));
    return MessageDigest.isEqual(expected, actual);
  }

  private byte[] hmacSha256(byte[] payload) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(new SecretKeySpec(appSecret, HMAC_ALGORITHM));
      return mac.doFinal(payload);
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
      throw new IllegalStateException("cannot compute webhook signature", e);
    }
  }

  // ── Wire format ─────────────────────────────────────────────────────────────

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Envelope {
    public String object;
    public List<Entry> entry;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Entry {
    public String id;
    public List<MessagingEvent> messaging;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class MessagingEvent {
    public Party sender;
    public Party recipient;
    public IncomingMessage message;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class Party {
    public String id;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class IncomingMessage {
    public String mid;
    public String text;
    public boolean is_echo;
  }
}
