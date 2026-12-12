package com.expressai.application.port.out;

import java.time.Duration;
import java.util.Objects;

/**
 * Abstraction over a binary object store. Implementations may target S3, GCS, on-disk storage,
 * etc. The port deliberately knows nothing about HTTP, AWS, or buckets — callers describe what
 * they want to store, the adapter decides where it lands and how it is fetched.
 *
 * <p>The {@code keySuffix} is the path the asset should occupy under the implementation's
 * configured root prefix (e.g. {@code "dailymenu/"} for the S3 adapter). Suffix segments must
 * not start with {@code /}; the adapter joins them as it sees fit.
 */
public interface ObjectStorageGateway {

  StoredObject upload(StoredObjectRequest request);

  /**
   * A time-limited GET URL for a stored object.
   *
   * <p>Needed because the bucket is not anonymously readable and Instagram's Content Publishing
   * API fetches {@code image_url} server-side. Callers mint this at the moment the URL is handed
   * out — never ahead of time — so a post scheduled for next week does not carry a URL that
   * expired last week.
   */
  String presignGet(String key, Duration ttl);

  /**
   * Fetches an object's bytes directly, server-side.
   *
   * <p>Needed for the illustrated-post photo slot: the backend downloads a previously rendered
   * page from storage to hand its bytes to the renderer as a data URL, rather than asking
   * Chromium to fetch a URL itself (see {@code InstagramCreativeRenderer}).
   *
   * @throws IllegalStateException when the backend is unreachable, unconfigured, or the key
   *     does not exist.
   */
  byte[] get(String key);

  /** Best-effort removal. Used to drop a superseded render after a re-render has replaced it. */
  void delete(String key);

  /** Inputs required to upload a single object. */
  record StoredObjectRequest(byte[] bytes, String contentType, String keySuffix) {

    public StoredObjectRequest {
      Objects.requireNonNull(bytes, "bytes");
      if (bytes.length == 0) {
        throw new IllegalArgumentException("bytes must not be empty");
      }
      if (contentType == null || contentType.isBlank()) {
        throw new IllegalArgumentException("contentType must not be blank");
      }
      if (keySuffix == null || keySuffix.isBlank()) {
        throw new IllegalArgumentException("keySuffix must not be blank");
      }
      if (keySuffix.startsWith("/")) {
        throw new IllegalArgumentException("keySuffix must not start with '/'");
      }
    }
  }

  /** What the storage backend gave us back: a stable storage key and a fetch URL. */
  record StoredObject(String key, String publicUrl) {

    public StoredObject {
      if (key == null || key.isBlank()) {
        throw new IllegalArgumentException("key must not be blank");
      }
      if (publicUrl == null || publicUrl.isBlank()) {
        throw new IllegalArgumentException("publicUrl must not be blank");
      }
    }
  }
}
