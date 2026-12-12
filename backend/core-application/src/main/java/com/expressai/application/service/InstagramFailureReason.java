package com.expressai.application.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a raw exception message into something safe to persist in {@code
 *  instagram_posts.failure_reason} and render back to the owner.
 *
 *  <p>The reason this exists: the image handed to Meta is a <em>presigned</em> S3 URL — a bearer
 *  credential for the object, complete with {@code X-Amz-Signature}. Spring puts the request URI
 *  verbatim into its own message ({@code I/O error on POST request for "https://graph.instagram.com
 *  /…/me/media?image_url=<the whole signed URL>"}), so a network blip during publish would
 *  otherwise write that credential into Postgres and paint it on the dashboard. The renderer's own
 *  failures similarly carry the internal {@code http://localhost:3001/…} endpoint.
 *
 *  <p>What survives is the part the owner actually needs: Meta's error code and subcode — the
 *  thing that tells an expired token apart from a rate-limit ceiling — plus whatever prose came
 *  with it, truncated so one pathological message cannot fill the column.
 *
 *  <p>Deliberately shared by every path that persists a failure ({@link
 *  PublishInstagramLabPostService} and {@link RunDueInstagramPostsService}) so the two cannot
 *  drift into leaking different things. */
final class InstagramFailureReason {

  /** Long enough for a Meta error body with its code, subcode and message; short enough that a
   *  stack-trace-flavoured message cannot bloat the row or the dashboard card. */
  static final int MAX_LENGTH = 300;

  static final String URL_PLACEHOLDER = "[url]";

  /** Any absolute http(s) URL, up to the first whitespace. Quotes and the usual sentence
   *  punctuation are excluded so the surrounding message stays readable. */
  private static final Pattern URL = Pattern.compile("https?://[^\\s\"'<>]+");

  private InstagramFailureReason() {}

  /** Redacts every URL in {@code message} and truncates the result. Null or blank input becomes a
   *  fixed generic reason rather than a null column — an owner staring at a FAILED post with no
   *  reason at all has nothing to act on. */
  static String sanitize(String message) {
    return sanitize(message, "the publish failed without a reason from Instagram");
  }

  /** As {@link #sanitize(String)}, with the caller's own wording for a message-less failure.
   *  Generation failures reach the same column but never went near Instagram, so telling their
   *  owner "the publish failed" would send them looking in the wrong place. */
  static String sanitize(String message, String fallback) {
    if (message == null || message.isBlank()) {
      return fallback;
    }
    String redacted =
        URL.matcher(message).replaceAll(Matcher.quoteReplacement(URL_PLACEHOLDER));
    if (redacted.length() <= MAX_LENGTH) {
      return redacted;
    }
    return redacted.substring(0, MAX_LENGTH - 1) + "…";
  }
}
