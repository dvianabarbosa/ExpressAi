package com.expressai.web.instagram;

import com.expressai.application.port.in.ConnectInstagramUseCase;
import com.expressai.application.port.in.DisconnectInstagramUseCase;
import com.expressai.application.port.in.PublishInstagramPostUseCase;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.web.bot.BotDtos.BotResponse;
import com.expressai.web.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Business Login for Instagram. {@code GET /connect/start} validates the bot and hands the browser
 * the instagram.com authorize URL (full-page redirect — no JS SDK); the OAuth redirect lands on
 * the frontend, which POSTs {@code /connect/complete} with the code + state. The state is an
 * HMAC-signed {@code botId.expiry.nonce} so the callback can be tied to the bot and can't be
 * forged (CSRF). Gated by {@code expressai.features.instagram-enabled} like Coexistence.
 */
@RestController
@RequestMapping("/api/instagram")
public class InstagramConnectController {

  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final long STATE_TTL_SECONDS = 15 * 60;
  private static final String SCOPES = "instagram_business_basic,instagram_business_manage_messages,"
      + "instagram_business_content_publish";

  private final ConnectInstagramUseCase connect;
  private final DisconnectInstagramUseCase disconnect;
  private final PublishInstagramPostUseCase publish;
  private final boolean enabled;
  private final String appId;
  private final String redirectUri;
  private final byte[] stateKey;
  private final SecureRandom random = new SecureRandom();

  public InstagramConnectController(
      ConnectInstagramUseCase connect,
      DisconnectInstagramUseCase disconnect,
      PublishInstagramPostUseCase publish,
      @Value("${expressai.features.instagram-enabled:true}") boolean enabled,
      @Value("${expressai.instagram.app-id:}") String appId,
      @Value("${expressai.instagram.redirect-uri:}") String redirectUri,
      @Value("${expressai.instagram.app-secret:}") String appSecret) {
    this.connect = connect;
    this.disconnect = disconnect;
    this.publish = publish;
    this.enabled = enabled;
    this.appId = appId;
    this.redirectUri = redirectUri;
    this.stateKey = appSecret.getBytes(StandardCharsets.UTF_8);
  }

  @GetMapping("/connect/start")
  public StartResponse start(@CurrentUser UserId userId, @RequestParam("botId") String botId) {
    requireEnabledAndConfigured();
    connect.assertCanConnect(userId, BotId.of(botId));
    long expiry = (System.currentTimeMillis() / 1000) + STATE_TTL_SECONDS;
    String state = mintState(botId, expiry);
    String authorizeUrl = "https://www.instagram.com/oauth/authorize"
        + "?client_id=" + urlEncode(appId)
        + "&redirect_uri=" + urlEncode(redirectUri)
        + "&response_type=code"
        + "&scope=" + urlEncode(SCOPES)
        + "&state=" + urlEncode(state);
    return new StartResponse(authorizeUrl, state);
  }

  @PostMapping("/connect/complete")
  public BotResponse complete(
      @CurrentUser UserId userId, @Valid @RequestBody CompleteRequest request) {
    requireEnabledAndConfigured();
    if (!stateMatches(request.state(), request.botId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Invalid or expired Instagram connect state.");
    }
    try {
      Bot bot = connect.connect(new ConnectInstagramUseCase.Command(
          userId, BotId.of(request.botId()), request.code(), redirectUri));
      return BotResponse.from(bot);
    } catch (IllegalStateException ex) {
      // e.g. the Instagram account is already connected to another bot.
      throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage());
    }
  }

  /** Deliberately not gated by {@code instagram-enabled}: an owner must be able to unbind even
   *  while onboarding is disabled (same rationale as the Coexistence disconnect). */
  @PostMapping("/disconnect")
  public BotResponse disconnect(
      @CurrentUser UserId userId, @Valid @RequestBody DisconnectRequest request) {
    Bot bot = disconnect.disconnect(
        new DisconnectInstagramUseCase.Command(userId, BotId.of(request.botId())));
    return BotResponse.from(bot);
  }

  /** Publishes one image post to the bot's connected Instagram account. Like {@link #disconnect},
   *  deliberately not gated by {@code instagram-enabled}: it uses the stored per-account token and
   *  needs none of the Business Login app config. */
  @PostMapping("/publish")
  public PublishResponse publish(
      @CurrentUser UserId userId, @Valid @RequestBody PublishRequest request) {
    String mediaId = publish.publish(new PublishInstagramPostUseCase.Command(
        userId, BotId.of(request.botId()), request.imageUrl(), request.caption()));
    return new PublishResponse(mediaId);
  }

  private void requireEnabledAndConfigured() {
    if (!enabled) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Instagram connection is currently disabled.");
    }
    if (appId.isBlank() || redirectUri.isBlank() || stateKey.length == 0) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Instagram connection is not configured.");
    }
  }

  // ── State (CSRF) ────────────────────────────────────────────────────────────

  private String mintState(String botId, long expiryEpochSeconds) {
    byte[] nonceBytes = new byte[8];
    random.nextBytes(nonceBytes);
    String payload = botId + "." + expiryEpochSeconds + "." + HexFormat.of().formatHex(nonceBytes);
    return payload + "." + HexFormat.of().formatHex(hmac(payload));
  }

  private boolean stateMatches(String state, String botId) {
    if (state == null) {
      return false;
    }
    int lastDot = state.lastIndexOf('.');
    if (lastDot <= 0) {
      return false;
    }
    String payload = state.substring(0, lastDot);
    byte[] providedSig;
    try {
      providedSig = HexFormat.of().parseHex(state.substring(lastDot + 1));
    } catch (IllegalArgumentException e) {
      return false;
    }
    if (!MessageDigest.isEqual(providedSig, hmac(payload))) {
      return false;
    }
    String[] parts = payload.split("\\.");
    if (parts.length != 3 || !parts[0].equals(botId)) {
      return false;
    }
    try {
      return Long.parseLong(parts[1]) >= System.currentTimeMillis() / 1000;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  private byte[] hmac(String payload) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(new SecretKeySpec(stateKey, HMAC_ALGORITHM));
      return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
      throw new IllegalStateException("cannot sign instagram connect state", e);
    }
  }

  private static String urlEncode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  public record StartResponse(String authorizeUrl, String state) {}

  public record CompleteRequest(
      @NotBlank String botId, @NotBlank String code, @NotBlank String state) {}

  public record DisconnectRequest(@NotBlank String botId) {}

  public record PublishRequest(
      @NotBlank String botId, @NotBlank String imageUrl, String caption) {}

  public record PublishResponse(String mediaId) {}
}
