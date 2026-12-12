package com.expressai.external.storage;

import com.expressai.application.port.out.ObjectStorageGateway;
import java.time.Duration;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * Uploads object bytes to AWS S3 using the v2 SDK. The adapter is configuration-driven via
 * {@link S3StorageProperties} — no AWS credential lookup chain — so misconfiguration fails fast
 * at startup rather than producing surprising bucket reads.
 *
 * <p>Returned {@code publicUrl} uses the virtual-hosted style:
 * {@code https://{bucket}.s3.{region}.amazonaws.com/{key}}. This URL is reachable only if the
 * bucket (or the object's prefix) permits public read. For private buckets, {@code presignGet}
 * generates time-limited signed URLs — needed because the bucket is not anonymously readable and
 * Meta's Content Publishing API fetches {@code image_url} server-side.
 */
@Component
@EnableConfigurationProperties(S3StorageProperties.class)
public class S3ObjectStorageAdapter implements ObjectStorageGateway {

  private static final Logger log = LoggerFactory.getLogger(S3ObjectStorageAdapter.class);

  private final S3StorageProperties props;
  private final S3Client client;
  private final S3Presigner presigner;

  public S3ObjectStorageAdapter(S3StorageProperties props) {
    this.props = Objects.requireNonNull(props, "props");
    if (!props.isConfigured()) {
      log.warn("[S3] storage properties are not fully configured — uploads will fail at runtime");
      this.client = null;
      this.presigner = null;
    } else {
      var credentialsProvider =
          StaticCredentialsProvider.create(
              AwsBasicCredentials.create(
                  props.getAccessKeyId(), props.getSecretAccessKey()));
      this.client =
          S3Client.builder()
              .region(Region.of(props.getRegion()))
              .credentialsProvider(credentialsProvider)
              .build();
      this.presigner =
          S3Presigner.builder()
              .region(Region.of(props.getRegion()))
              .credentialsProvider(credentialsProvider)
              .build();
    }
  }

  @Override
  public StoredObject upload(StoredObjectRequest request) {
    Objects.requireNonNull(request, "request");
    if (client == null) {
      throw new IllegalStateException(
          "S3 storage is not configured — check expressai.s3.* environment variables");
    }

    String key = composeKey(request.keySuffix());
    client.putObject(
        PutObjectRequest.builder()
            .bucket(props.getBucket())
            .key(key)
            .contentType(request.contentType())
            .contentLength((long) request.bytes().length)
            .build(),
        RequestBody.fromBytes(request.bytes()));

    String publicUrl = canonicalUrl(props.getBucket(), props.getRegion(), key);
    return new StoredObject(key, publicUrl);
  }

  @Override
  public String presignGet(String key, Duration ttl) {
    if (key == null || key.isBlank()) {
      throw new IllegalArgumentException("key must not be blank");
    }
    Objects.requireNonNull(ttl, "ttl");
    if (presigner == null) {
      throw new IllegalStateException(
          "S3 storage is not configured — check expressai.s3.* environment variables");
    }
    GetObjectPresignRequest request = GetObjectPresignRequest.builder()
        .signatureDuration(ttl)
        .getObjectRequest(b -> b.bucket(props.getBucket()).key(key))
        .build();
    return presigner.presignGetObject(request).url().toExternalForm();
  }

  @Override
  public byte[] get(String key) {
    if (key == null || key.isBlank()) {
      throw new IllegalArgumentException("key must not be blank");
    }
    if (client == null) {
      throw new IllegalStateException(
          "S3 storage is not configured — check expressai.s3.* environment variables");
    }
    try {
      return client
          .getObjectAsBytes(GetObjectRequest.builder().bucket(props.getBucket()).key(key).build())
          .asByteArray();
    } catch (SdkException e) {
      throw new IllegalStateException("[S3] could not fetch object " + key + ": " + e.getMessage(), e);
    }
  }

  @Override
  public void delete(String key) {
    if (key == null || key.isBlank() || client == null) {
      return;
    }
    try {
      client.deleteObject(b -> b.bucket(props.getBucket()).key(key));
    } catch (RuntimeException e) {
      // Best-effort: a stranded object costs pennies; failing a re-render over it costs the owner
      // their post.
      log.info("[S3] could not delete superseded object {}: {}", key, e.getMessage());
    }
  }

  /** Joins the configured prefix with the suffix the caller provided, normalising slashes. */
  private String composeKey(String suffix) {
    String prefix = props.getKeyPrefix();
    if (prefix == null || prefix.isEmpty()) {
      return suffix;
    }
    String trimmedPrefix = prefix.endsWith("/") ? prefix : prefix + "/";
    return trimmedPrefix + suffix;
  }

  static String canonicalUrl(String bucket, String region, String key) {
    return "https://" + bucket + ".s3." + region + ".amazonaws.com/" + key;
  }
}
