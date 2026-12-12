package com.expressai.external.document;

import com.expressai.application.port.out.BotDocumentStorageGateway;
import java.time.Duration;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * S3-backed storage for bot knowledge documents. Mirrors {@code S3ObjectStorageAdapter} but
 * targets a separate bucket and exposes a delete operation (documents can be removed from the
 * UI, catalog assets cannot — different lifetime semantics).
 *
 * <p>Final key layout: {@code {keyPrefix}{botFolder}/{filename}}, e.g.
 * {@code knowledgment/+5511999999999/abc123-menu.pdf}.
 */
@Component
@EnableConfigurationProperties(S3DocumentStorageProperties.class)
public class S3BotDocumentStorageAdapter implements BotDocumentStorageGateway {

  private static final Logger log = LoggerFactory.getLogger(S3BotDocumentStorageAdapter.class);

  private final S3DocumentStorageProperties props;
  private final S3Client client;

  public S3BotDocumentStorageAdapter(S3DocumentStorageProperties props) {
    this.props = Objects.requireNonNull(props, "props");
    if (!props.isConfigured()) {
      log.warn(
          "[S3 documents] storage is not fully configured — document uploads will fail at runtime");
      this.client = null;
    } else {
      this.client =
          S3Client.builder()
              .region(Region.of(props.getRegion()))
              .credentialsProvider(
                  StaticCredentialsProvider.create(
                      AwsBasicCredentials.create(
                          props.getAccessKeyId(), props.getSecretAccessKey())))
              // Bounds every call — download and upload alike — so a stalled S3 request can't
              // pin the webhook thread that now reads inbound photos here at AI-call time. See
              // the field comments on S3DocumentStorageProperties for the value rationale.
              .overrideConfiguration(
                  ClientOverrideConfiguration.builder()
                      .apiCallTimeout(Duration.ofMillis(props.getApiCallTimeoutMs()))
                      .apiCallAttemptTimeout(
                          Duration.ofMillis(props.getApiCallAttemptTimeoutMs()))
                      .build())
              .build();
    }
  }

  @Override
  public StoredDocument upload(StoredDocumentRequest request) {
    Objects.requireNonNull(request, "request");
    ensureConfigured();

    String key = composeKey(request.botFolder(), request.filename());
    client.putObject(
        PutObjectRequest.builder()
            .bucket(props.getBucket())
            .key(key)
            .contentType(request.contentType())
            .contentLength((long) request.bytes().length)
            .build(),
        RequestBody.fromBytes(request.bytes()));
    String publicUrl = canonicalUrl(props.getBucket(), props.getRegion(), key);
    return new StoredDocument(key, publicUrl);
  }

  @Override
  public byte[] download(String storageKey) {
    ensureConfigured();
    if (storageKey == null || storageKey.isBlank()) {
      throw new IllegalArgumentException("storageKey must not be blank");
    }
    ResponseBytes<GetObjectResponse> response =
        client.getObjectAsBytes(
            GetObjectRequest.builder().bucket(props.getBucket()).key(storageKey).build());
    return response.asByteArray();
  }

  @Override
  public void delete(String storageKey) {
    ensureConfigured();
    if (storageKey == null || storageKey.isBlank()) {
      throw new IllegalArgumentException("storageKey must not be blank");
    }
    client.deleteObject(
        DeleteObjectRequest.builder().bucket(props.getBucket()).key(storageKey).build());
  }

  private void ensureConfigured() {
    if (client == null) {
      throw new IllegalStateException(
          "S3 documents storage is not configured — check expressai.documents.s3.* env vars");
    }
  }

  private String composeKey(String botFolder, String filename) {
    String prefix = props.getKeyPrefix();
    String normalizedPrefix = (prefix == null || prefix.isEmpty()) ? "" : prefix;
    if (!normalizedPrefix.isEmpty() && !normalizedPrefix.endsWith("/")) {
      normalizedPrefix = normalizedPrefix + "/";
    }
    return normalizedPrefix + botFolder + "/" + filename;
  }

  static String canonicalUrl(String bucket, String region, String key) {
    return "https://" + bucket + ".s3." + region + ".amazonaws.com/" + key;
  }
}
