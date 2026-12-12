package com.expressai.external.instagram;

import com.expressai.application.port.out.InstagramGateway;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Adapter against the Instagram Messaging API on {@code graph.instagram.com}.
 *
 *  <p>Send text: {@code POST /{version}/me/messages} with the connected account's Bearer token
 *  and a {@code {recipient:{id},message:{text}}} body — "me" resolves to the token's account, so
 *  no account id rides in the path. */
@Component
public class GraphInstagramGateway implements InstagramGateway {

  private static final Logger log = LoggerFactory.getLogger(GraphInstagramGateway.class);

  /** {@code timestamp} comes back as {@code 2017-05-26T20:29:38+0000} (RFC 822 offset, no colon)
   *  rather than the colon-separated ISO-8601 offset {@link Instant#parse} accepts. */
  private static final DateTimeFormatter MEDIA_TIMESTAMP_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ");

  /** Meta marks its own flaky failures with {@code "is_transient": true} in the error body —
   *  the response the docs describe as "retry your request later". Matching tolerates the
   *  whitespace variants the Graph API actually emits. */
  private static final java.util.regex.Pattern TRANSIENT_MARKER =
      java.util.regex.Pattern.compile("\"is_transient\"\\s*:\\s*true");

  private final RestClient graphClient;
  private final String apiVersion;
  private final long pollIntervalMs;
  private final int maxPollAttempts;
  private final long transientRetryDelayMs;

  public GraphInstagramGateway(
      RestClient instagramGraphRestClient,
      @Value("${expressai.instagram.api-version:v23.0}") String apiVersion,
      @Value("${expressai.instagram.publish-poll-interval-ms:2000}") long pollIntervalMs,
      @Value("${expressai.instagram.publish-poll-attempts:15}") int maxPollAttempts,
      @Value("${expressai.instagram.transient-retry-delay-ms:2000}") long transientRetryDelayMs) {
    this.graphClient = instagramGraphRestClient;
    this.apiVersion = apiVersion;
    this.pollIntervalMs = pollIntervalMs;
    this.maxPollAttempts = maxPollAttempts;
    this.transientRetryDelayMs = transientRetryDelayMs;
  }

  /** Runs one Graph POST leg, retrying exactly once when Meta answers with a failure it itself
   *  labels transient. Anything else — including a second transient failure — propagates
   *  unchanged, so a real problem still reaches the owner verbatim. The container-status polls
   *  have their own loop and never come through here. */
  private <T> T withTransientRetry(java.util.function.Supplier<T> call) {
    try {
      return call.get();
    } catch (org.springframework.web.client.RestClientResponseException e) {
      if (!TRANSIENT_MARKER.matcher(e.getResponseBodyAsString()).find()) {
        throw e;
      }
      log.info("[Instagram] transient Meta error, retrying once: {}", e.getMessage());
      sleepFor(transientRetryDelayMs);
      return call.get();
    }
  }

  private static void sleepFor(long millis) {
    if (millis <= 0) {
      return;
    }
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("[Instagram] interrupted before the transient retry", e);
    }
  }

  @Override
  public String sendText(String accessToken, String recipientIgsid, String text) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("recipient", Map.of("id", recipientIgsid));
    payload.put("message", Map.of("text", text));
    SendResponse response = graphClient.post()
        .uri("/{version}/me/messages", apiVersion)
        .header("Authorization", "Bearer " + accessToken)
        .body(payload)
        .retrieve()
        .body(SendResponse.class);
    return response == null ? null : response.message_id;
  }

  @Override
  public String publishImage(String accessToken, String imageUrl, String caption) {
    IdResponse container = withTransientRetry(() -> graphClient.post()
        .uri("/{version}/me/media?image_url={imageUrl}&caption={caption}",
            apiVersion, imageUrl, caption)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(IdResponse.class));
    if (container == null || container.id == null || container.id.isBlank()) {
      // Without this the publish leg would still fire, with an empty creation_id.
      throw new IllegalStateException("[Instagram] media container came back without an id");
    }
    awaitContainerFinished(accessToken, container.id);
    IdResponse published = withTransientRetry(() -> graphClient.post()
        .uri("/{version}/me/media_publish?creation_id={creationId}", apiVersion, container.id)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(IdResponse.class));
    return published == null ? null : published.id;
  }

  @Override
  public String publishCarousel(String accessToken, List<String> imageUrls, String caption) {
    List<String> children = new ArrayList<>();
    for (String imageUrl : imageUrls) {
      IdResponse item = withTransientRetry(() -> graphClient.post()
          .uri("/{version}/me/media?image_url={imageUrl}&is_carousel_item=true",
              apiVersion, imageUrl)
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(IdResponse.class));
      if (item == null || item.id == null || item.id.isBlank()) {
        throw new IllegalStateException(
            "[Instagram] carousel item container came back without an id");
      }
      awaitContainerFinished(accessToken, item.id);
      children.add(item.id);
    }
    IdResponse parent = withTransientRetry(() -> graphClient.post()
        .uri("/{version}/me/media?media_type=CAROUSEL&children={children}&caption={caption}",
            apiVersion, String.join(",", children), caption)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(IdResponse.class));
    if (parent == null || parent.id == null || parent.id.isBlank()) {
      throw new IllegalStateException("[Instagram] carousel container came back without an id");
    }
    awaitContainerFinished(accessToken, parent.id);
    IdResponse published = withTransientRetry(() -> graphClient.post()
        .uri("/{version}/me/media_publish?creation_id={creationId}", apiVersion, parent.id)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .body(IdResponse.class));
    return published == null ? null : published.id;
  }

  /** Meta builds the media container asynchronously. Publishing before it reports {@code FINISHED}
   *  fails with code 9007 "Media ID is not available" — observed on plain images, not just video —
   *  so poll until it is ready. */
  private void awaitContainerFinished(String accessToken, String containerId) {
    for (int attempt = 0; attempt < maxPollAttempts; attempt++) {
      StatusResponse status = graphClient.get()
          .uri("/{version}/{containerId}?fields=status_code", apiVersion, containerId)
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(StatusResponse.class);
      String code = status == null ? null : status.status_code;
      if ("FINISHED".equals(code)) {
        return;
      }
      if ("ERROR".equals(code) || "EXPIRED".equals(code)) {
        throw new IllegalStateException("[Instagram] media container " + code);
      }
      if (attempt < maxPollAttempts - 1) {
        sleep();
      }
    }
    throw new IllegalStateException(
        "[Instagram] media container not ready after " + maxPollAttempts + " checks");
  }

  private void sleep() {
    if (pollIntervalMs <= 0) {
      return;
    }
    try {
      Thread.sleep(pollIntervalMs);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("[Instagram] interrupted while waiting for the container", e);
    }
  }

  @Override
  public Optional<String> fetchUsername(String accessToken, String igsid) {
    try {
      ProfileResponse response = graphClient.get()
          .uri("/{version}/{igsid}?fields=username", apiVersion, igsid)
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(ProfileResponse.class);
      if (response == null || response.username == null || response.username.isBlank()) {
        return Optional.empty();
      }
      return Optional.of(response.username.trim());
    } catch (RuntimeException e) {
      // Best-effort: profile access can be denied (privacy) — display falls back to the IGSID.
      log.info("[Instagram] username lookup failed for {}: {}", igsid, e.getMessage());
      return Optional.empty();
    }
  }

  @Override
  public void subscribeApp(String accessToken) {
    graphClient.post()
        .uri("/{version}/me/subscribed_apps?subscribed_fields=messages", apiVersion)
        .header("Authorization", "Bearer " + accessToken)
        .retrieve()
        .toBodilessEntity();
  }

  @Override
  public List<RecentMedia> fetchRecentMedia(String accessToken, int limit) {
    try {
      RecentMediaResponse response = graphClient.get()
          .uri("/{version}/me/media"
              + "?fields=id,media_type,media_url,thumbnail_url,timestamp&limit={limit}",
              apiVersion, limit)
          .header("Authorization", "Bearer " + accessToken)
          .retrieve()
          .body(RecentMediaResponse.class);
      if (response == null || response.data == null) {
        return List.of();
      }
      return response.data.stream()
          .filter(item -> item.id != null && item.timestamp != null && previewUrlOf(item) != null)
          .map(item -> new RecentMedia(
              item.id, previewUrlOf(item),
              OffsetDateTime.parse(item.timestamp, MEDIA_TIMESTAMP_FORMAT).toInstant()))
          .toList();
    } catch (RuntimeException e) {
      // Best-effort, like fetchUsername: the grid is a nicety and must never fail the page.
      log.info("[Instagram] recent media fetch failed: {}", e.getMessage());
      return List.of();
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class SendResponse {
    public String recipient_id;
    public String message_id;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class IdResponse {
    public String id;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class StatusResponse {
    public String status_code;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class ProfileResponse {
    public String username;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class RecentMediaResponse {
    public List<MediaItem> data;
  }

  /** The URL the grid can actually put in an {@code <img>}. For a VIDEO (a Reel), {@code
   *  media_url} is the MP4 itself and would render as a broken cell, so the poster frame Meta
   *  returns alongside it is preferred; images have no {@code thumbnail_url} and keep using
   *  {@code media_url}. Null when neither is present — the caller drops the item. */
  private static String previewUrlOf(MediaItem item) {
    if ("VIDEO".equals(item.media_type) && item.thumbnail_url != null
        && !item.thumbnail_url.isBlank()) {
      return item.thumbnail_url;
    }
    return item.media_url;
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  static class MediaItem {
    public String id;
    public String media_type;
    public String media_url;
    public String thumbnail_url;
    public String timestamp;
  }
}
