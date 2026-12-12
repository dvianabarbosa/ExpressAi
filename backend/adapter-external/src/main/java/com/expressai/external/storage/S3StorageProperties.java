package com.expressai.external.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * S3 connection settings. {@code keyPrefix} is the path inside the bucket (e.g.
 * {@code "dailymenu/"}) that all uploaded asset keys are anchored under — useful for sharing one
 * bucket across multiple environments or feature areas. Region is required and used to compute
 * the canonical virtual-hosted URL.
 */
@ConfigurationProperties(prefix = "expressai.s3")
public class S3StorageProperties {

  private String accessKeyId = "";
  private String secretAccessKey = "";
  private String region = "";
  private String bucket = "";
  private String keyPrefix = "";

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

  public boolean isConfigured() {
    return !accessKeyId.isBlank()
        && !secretAccessKey.isBlank()
        && !region.isBlank()
        && !bucket.isBlank();
  }
}
