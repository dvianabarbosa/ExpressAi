package com.expressai.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound gateway for the Instagram Messaging API ({@code graph.instagram.com}). Unlike
 *  {@link WhatsappGateway} — whose client carries one global platform token — Instagram tokens
 *  are per connected account (long-lived Instagram User tokens stored on the bot), so every call
 *  takes the access token explicitly. */
public interface InstagramGateway {

  /** Sends a plain text DM to an Instagram user. {@code recipientIgsid} is the counterpart's
   *  Instagram-scoped id from the inbound webhook. Returns the provider message id ({@code mid}),
   *  or null when the API answered without one. */
  String sendText(String accessToken, String recipientIgsid, String text);

  /** Publishes a single image post to the connected account's own feed. Two Graph calls, as the
   *  Content Publishing API requires: a media container ({@code POST /me/media}) and then the
   *  publish step ({@code POST /me/media_publish}). {@code imageUrl} must be a public, un-authenticated
   *  JPEG URL — Meta fetches it server-side. Returns the published media id. */
  String publishImage(String accessToken, String imageUrl, String caption);

  /** Publishes a multi-image carousel to the connected account's feed. The Content Publishing
   *  API's three-step sequence: one container per image ({@code is_carousel_item=true}, no
   *  caption), a parent {@code media_type=CAROUSEL} container carrying {@code children} and the
   *  caption, then the publish step. Every URL must be publicly fetchable JPEG, like {@link
   *  #publishImage}. At most 10 items — the caller enforces it. Returns the published media id. */
  String publishCarousel(String accessToken, List<String> imageUrls, String caption);

  /** The counterpart's Instagram handle, for display. Best-effort: empty on any API failure —
   *  a missing username must never block message handling. */
  Optional<String> fetchUsername(String accessToken, String igsid);

  /** Subscribes this app to the connected account's webhook events ({@code messages}). Meta
   *  requires this per-account call ({@code POST /me/subscribed_apps}) on top of the app-level
   *  webhook configuration before message events start flowing. */
  void subscribeApp(String accessToken);

  /** The connected account's most recent media (any origin, not just Lab posts), newest first —
   *  feeds the Lab's grid preview so it reflects the real feed rather than only what the Lab has
   *  produced. Best-effort: implementations should return an empty list on any API failure,
   *  mirroring {@link #fetchUsername} — a grid is a nicety and must never fail the page. */
  List<RecentMedia> fetchRecentMedia(String accessToken, int limit);

  /** One item from the account's media feed, trimmed to what the grid needs. */
  record RecentMedia(String id, String mediaUrl, Instant timestamp) {}
}
