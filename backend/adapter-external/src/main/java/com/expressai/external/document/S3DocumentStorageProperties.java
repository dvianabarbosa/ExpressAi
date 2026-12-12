package com.expressai.external.document;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3 settings for the bot knowledge document bucket. Distinct from {@code expressai.s3.*} so the
 * documents bucket (expressaidocs) can be configured and have its own IAM scope independent of
 * the catalog assets bucket.
 *
 * <p>{@code keyPrefix} (e.g. {@code "knowledgment/"}) anchors all uploaded keys. Per-upload key
 * structure is {@code {keyPrefix}{botFolder}/{filename}} where {@code botFolder} is the bot's
 * WhatsApp phone number, or a fallback bot/{botId} for bots without a number yet.
 */
@ConfigurationProperties(prefix = "expressai.documents.s3")
public class S3DocumentStorageProperties {

  private String accessKeyId = "";
  private String secretAccessKey = "";
  private String region = "";
  private String bucket = "";
  private String keyPrefix = "";

  // Bound the S3 client so a stalled request can't pin a webhook thread: inbound photos are now
  // downloaded from this bucket at AI-call time, up to 3 times per turn, synchronously on the
  // request thread (see IngestIncomingWhatsappMessageService#loadInboundImages). apiCallTimeoutMs
  // caps a single S3 call end-to-end across all SDK-internal retries, so raising the attempt
  // timeout can never multiply into minutes. 15s comfortably covers this bucket's largest
  // legitimate object today — a 10 MB owner-uploaded PDF (see BotDocumentController's ceiling)
  // moving within-region to/from S3 — while bounding the worst case for 3 sequential photo
  // downloads to ~45s instead of ~270s.
  private long apiCallTimeoutMs = 15_000;
  private long apiCallAttemptTimeoutMs = 8_000;

  public String getAccessKeyId() { return accessKeyId; }
  public void setAccessKeyId(String accessKeyId) { this.accessKeyId = accessKeyId; }

  public String getSecretAccessKey() { return secretAccessKey; }
  public void setSecretAccessKey(String secretAccessKey) { this.secretAccessKey = secretAccessKey; }

  public String getRegion() { return region; }
  public void setRegion(String region) { this.region = region; }

  public String getBucket() { return bucket; }
  public void setBucket(String bucket) { this.bucket = bucket; }

  public String getKeyPrefix() { return keyPrefix; }
  public void setKeyPrefix(String keyPrefix) { this.keyPrefix = keyPrefix; }

  public long getApiCallTimeoutMs() { return apiCallTimeoutMs; }
  public void setApiCallTimeoutMs(long apiCallTimeoutMs) { this.apiCallTimeoutMs = apiCallTimeoutMs; }

  public long getApiCallAttemptTimeoutMs() { return apiCallAttemptTimeoutMs; }

  public void setApiCallAttemptTimeoutMs(long apiCallAttemptTimeoutMs) {
    this.apiCallAttemptTimeoutMs = apiCallAttemptTimeoutMs;
  }

  public boolean isConfigured() {
    return !accessKeyId.isBlank()
        && !secretAccessKey.isBlank()
        && !region.isBlank()
        && !bucket.isBlank();
  }
}
