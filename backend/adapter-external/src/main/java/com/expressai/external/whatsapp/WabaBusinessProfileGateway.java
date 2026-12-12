package com.expressai.external.whatsapp;

import com.expressai.application.log.LogText;
import com.expressai.application.port.out.WhatsappBusinessProfileGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Adapter for the WhatsApp Business profile photo on Meta's Cloud API.
 *
 * <p>Import: {@code GET /<phone-number-id>/whatsapp_business_profile?fields=profile_picture_url}
 * returns a short-lived lookaside URL; we download the bytes immediately and re-encode them as a
 * compact JPEG data URL so the stored avatar never expires.
 *
 * <p>Push: the photo bytes go through the same Resumable Upload session flow as template header
 * images (see {@link WabaTemplateGateway#uploadHeaderImage}), and the returned {@code h:...}
 * handle is posted as {@code profile_picture_handle}.
 */
@Component
public class WabaBusinessProfileGateway implements WhatsappBusinessProfileGateway {

  private static final Logger log = LoggerFactory.getLogger(WabaBusinessProfileGateway.class);

  /** Stored-avatar edge: keeps the base64 data URL a few tens of KB. */
  private static final int IMPORT_SIZE = 512;
  /** WhatsApp's recommended profile photo size (min 192, max 640). */
  private static final int PUSH_SIZE = 640;
  private static final float JPEG_QUALITY = 0.85f;

  private static final Pattern DATA_URL = Pattern.compile("^data:image/[\\w.+-]+;base64,(.+)$");

  private final RestClient client;
  private final RestClient mediaClient;
  /** Token-less client for owner-provided avatar URLs — the WABA token must not leak to them. */
  private final RestClient plainClient;
  private final String apiVersion;
  private final String appId;
  private final String accessToken;
  private final ObjectMapper mapper;

  public WabaBusinessProfileGateway(
      RestClient wabaGraphRestClient,
      RestClient wabaMediaRestClient,
      @Value("${expressai.whatsapp.waba.api-version:v21.0}") String apiVersion,
      @Value("${expressai.whatsapp.waba.app-id:}") String appId,
      @Value("${expressai.whatsapp.waba.access-token:}") String accessToken,
      ObjectMapper mapper,
      RestClient.Builder builder) {
    this.client = wabaGraphRestClient;
    this.mediaClient = wabaMediaRestClient;
    this.plainClient = builder.build();
    this.apiVersion = apiVersion;
    this.appId = appId;
    this.accessToken = accessToken;
    this.mapper = mapper;
  }

  @Override
  public Optional<String> fetchProfilePictureDataUrl(String phoneNumberId) {
    String id = requireNonBlank(phoneNumberId, "phoneNumberId");
    String pictureUrl;
    try {
      String body = client.get()
          .uri(uri -> uri.path("/{v}/{phoneNumberId}/whatsapp_business_profile")
              .queryParam("fields", "profile_picture_url")
              .build(apiVersion, id))
          .retrieve()
          .body(String.class);
      pictureUrl = text(readTree(body).path("data").path(0), "profile_picture_url");
    } catch (RestClientResponseException ex) {
      throw graphError("profile fetch", id, ex);
    }
    if (pictureUrl == null || pictureUrl.isBlank()) {
      return Optional.empty();
    }
    // The lookaside URL is Meta's own CDN, so downloading through the authorized media client
    // is safe; it expires quickly, hence the immediate re-encode to a data URL.
    byte[] raw;
    try {
      raw = mediaClient.get().uri(pictureUrl).retrieve().body(byte[].class);
    } catch (RestClientResponseException ex) {
      throw graphError("profile photo download", id, ex);
    }
    if (raw == null || raw.length == 0) {
      return Optional.empty();
    }
    byte[] jpeg = normalizeToSquareJpeg(raw, IMPORT_SIZE);
    log.info("[waba-profile] imported photo phoneNumberId={} bytes={}", id, jpeg.length);
    return Optional.of("data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg));
  }

  @Override
  public void setProfilePicture(String phoneNumberId, String avatarUrl) {
    String id = requireNonBlank(phoneNumberId, "phoneNumberId");
    byte[] jpeg = normalizeToSquareJpeg(resolveAvatarBytes(avatarUrl), PUSH_SIZE);
    String handle = uploadViaResumableSession(jpeg);
    try {
      client.post()
          .uri("/{v}/{phoneNumberId}/whatsapp_business_profile", apiVersion, id)
          .body(Map.of(
              "messaging_product", "whatsapp",
              "profile_picture_handle", handle))
          .retrieve()
          .toBodilessEntity();
      log.info("[waba-profile] pushed photo phoneNumberId={} bytes={}", id, jpeg.length);
    } catch (RestClientResponseException ex) {
      throw graphError("profile photo update", id, ex);
    }
  }

  private byte[] resolveAvatarBytes(String avatarUrl) {
    String value = requireNonBlank(avatarUrl, "avatarUrl");
    Matcher dataUrl = DATA_URL.matcher(value);
    if (dataUrl.matches()) {
      try {
        return Base64.getMimeDecoder().decode(dataUrl.group(1));
      } catch (IllegalArgumentException ex) {
        throw new IllegalArgumentException("The stored avatar image is not valid base64");
      }
    }
    if (!value.startsWith("http://") && !value.startsWith("https://")) {
      throw new IllegalArgumentException("The bot avatar must be an image URL or uploaded image");
    }
    try {
      byte[] bytes = plainClient.get().uri(value).retrieve().body(byte[].class);
      if (bytes == null || bytes.length == 0) {
        throw new IllegalArgumentException("The avatar URL returned no image data");
      }
      return bytes;
    } catch (RestClientResponseException ex) {
      throw new IllegalArgumentException(
          "Could not download the avatar image (HTTP " + ex.getStatusCode().value() + ")");
    }
  }

  /** Same session flow as template header images; see WabaTemplateGateway#uploadHeaderImage for
   *  the OAuth-header and session-id-encoding caveats it inherits. */
  private String uploadViaResumableSession(byte[] bytes) {
    if (appId == null || appId.isBlank()) {
      throw new IllegalStateException(
          "META_APP_ID is not configured — required to update the WhatsApp profile photo");
    }
    try {
      String sessionBody = client.post()
          .uri(uri -> uri.path("/{v}/{appId}/uploads")
              .queryParam("file_length", bytes.length)
              .queryParam("file_type", "image/jpeg")
              .build(apiVersion, appId))
          .retrieve()
          .body(String.class);
      String sessionId = text(readTree(sessionBody), "id");
      if (sessionId == null || sessionId.isBlank()) {
        throw new IllegalStateException("Meta upload session returned no id");
      }
      String uploadBody = client.post()
          .uri("/" + apiVersion + "/" + sessionId)
          .headers(headers -> {
            headers.set("Authorization", "OAuth " + accessToken);
            headers.set("file_offset", "0");
          })
          .contentType(MediaType.APPLICATION_OCTET_STREAM)
          .body(bytes)
          .retrieve()
          .body(String.class);
      String handle = text(readTree(uploadBody), "h");
      if (handle == null || handle.isBlank()) {
        throw new IllegalStateException("Meta upload returned no asset handle");
      }
      return handle;
    } catch (RestClientResponseException ex) {
      throw graphError("profile photo upload", appId, ex);
    }
  }

  /** Center-crops to a square, scales to {@code size} and re-encodes as JPEG. White backing keeps
   *  transparent PNG regions from turning black. */
  private static byte[] normalizeToSquareJpeg(byte[] input, int size) {
    BufferedImage src;
    try {
      src = ImageIO.read(new ByteArrayInputStream(input));
    } catch (IOException ex) {
      src = null;
    }
    if (src == null || src.getWidth() == 0 || src.getHeight() == 0) {
      // ImageIO covers JPEG/PNG/GIF/BMP; notably not WebP.
      throw new IllegalArgumentException("Unsupported or corrupt avatar image format");
    }
    int side = Math.min(src.getWidth(), src.getHeight());
    int sx = (src.getWidth() - side) / 2;
    int sy = (src.getHeight() - side) / 2;
    BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = out.createGraphics();
    try {
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, size, size);
      g.drawImage(src, 0, 0, size, size, sx, sy, sx + side, sy + side, null);
    } finally {
      g.dispose();
    }
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(JPEG_QUALITY);
      writer.setOutput(ios);
      writer.write(null, new IIOImage(out, null, null), param);
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to encode avatar image", ex);
    } finally {
      writer.dispose();
    }
    return bos.toByteArray();
  }

  private IllegalArgumentException graphError(
      String op, String subject, RestClientResponseException ex) {
    String message = extractGraphErrorMessage(ex.getResponseBodyAsString());
    log.warn("[waba-profile] {} failed subject={} httpStatus={} body={}",
        op, subject, ex.getStatusCode().value(), LogText.bounded(ex.getResponseBodyAsString()));
    return new IllegalArgumentException(
        message == null ? "WhatsApp " + op + " failed" : message);
  }

  private String extractGraphErrorMessage(String body) {
    if (body == null || body.isBlank()) return null;
    try {
      JsonNode error = mapper.readTree(body).get("error");
      if (error == null) return null;
      JsonNode userMsg = error.get("error_user_msg");
      if (userMsg != null && !userMsg.asText().isBlank()) return userMsg.asText();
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

  private static String text(JsonNode node, String field) {
    JsonNode v = node.get(field);
    return v == null || v.isNull() ? null : v.asText();
  }

  private static String requireNonBlank(String value, String field) {
    Objects.requireNonNull(value, field);
    if (value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
