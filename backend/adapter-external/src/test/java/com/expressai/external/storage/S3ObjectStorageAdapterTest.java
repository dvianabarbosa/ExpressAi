package com.expressai.external.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class S3ObjectStorageAdapterTest {

  @Test
  void canonicalUrlIsVirtualHostedStyle() {
    String url =
        S3ObjectStorageAdapter.canonicalUrl(
            "catalog-123456789012-eu-west-1-an", "eu-west-1", "dailymenu/u_1/a_1.png");

    assertThat(url)
        .isEqualTo(
            "https://catalog-123456789012-eu-west-1-an.s3.eu-west-1.amazonaws.com/dailymenu/u_1/a_1.png");
  }

  @Test
  void uploadFailsWhenNotConfigured() {
    S3StorageProperties props = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(props);

    assertThatThrownBy(
            () ->
                adapter.upload(
                    new com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest(
                        new byte[] {1}, "image/png", "u/x.png")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("expressai.s3");
  }

  @Test
  void propertiesIsConfiguredWhenAllFieldsSet() {
    S3StorageProperties props = new S3StorageProperties();
    props.setAccessKeyId("k");
    props.setSecretAccessKey("s");
    props.setRegion("eu-west-1");
    props.setBucket("b");

    assertThat(props.isConfigured()).isTrue();
  }

  @Test
  void propertiesIsNotConfiguredIfAnyFieldBlank() {
    S3StorageProperties props = new S3StorageProperties();
    props.setAccessKeyId("k");
    props.setSecretAccessKey("s");
    props.setRegion("eu-west-1");

    assertThat(props.isConfigured()).isFalse();
  }

  @Test
  void presigningWithoutConfigurationFailsLoudlyRatherThanReturningABrokenUrl() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    assertThatThrownBy(() -> adapter.presignGet("instagram-lab/b_1/p_1-1.jpg", Duration.ofMinutes(15)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not configured");
  }

  @Test
  void getFailsWhenNotConfigured() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    assertThatThrownBy(() -> adapter.get("instagram-lab/b_1/p_1-1.jpg"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("not configured");
  }

  @Test
  void getWithBlankKeyIsRejectedBeforeAnyAwsCall() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    assertThatThrownBy(() -> adapter.get("  "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aBlankKeyIsRejectedBeforeAnyAwsCall() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    assertThatThrownBy(() -> adapter.presignGet("  ", Duration.ofMinutes(15)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void deleteWithBlankKeyReturnsSilently() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    // Must not throw — delete is best-effort
    adapter.delete("  ");
    adapter.delete(null);
  }

  @Test
  void deleteWithUnconfiguredAdapterReturnsSilently() {
    S3StorageProperties unconfigured = new S3StorageProperties();
    S3ObjectStorageAdapter adapter = new S3ObjectStorageAdapter(unconfigured);

    // Must not throw — delete is best-effort even when not configured
    adapter.delete("instagram-lab/b_1/p_1-1.jpg");
  }
}
