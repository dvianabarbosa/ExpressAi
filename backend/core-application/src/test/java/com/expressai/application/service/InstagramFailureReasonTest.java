package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InstagramFailureReasonTest {

  @Test
  void a_presigned_url_inside_a_spring_io_error_is_redacted() {
    // Verbatim shape of Spring's ResourceAccessException message. The image_url query parameter
    // is a presigned S3 URL — a bearer credential for the object — and this message would
    // otherwise be written to failure_reason and rendered on the dashboard.
    String raw = "I/O error on POST request for \"https://graph.instagram.com/v23.0/me/media"
        + "?image_url=https%3A%2F%2Fbucket.s3.eu-west-3.amazonaws.com%2Fdailymenu%2Finstagram-lab"
        + "%2Fb_1%2Fp_1-1.jpg%3FX-Amz-Signature%3Ddeadbeefcafe\": Connection reset";

    String safe = InstagramFailureReason.sanitize(raw);

    assertThat(safe).doesNotContain("X-Amz-Signature");
    assertThat(safe).doesNotContain("https://");
    assertThat(safe).contains(InstagramFailureReason.URL_PLACEHOLDER);
    assertThat(safe).contains("I/O error").contains("Connection reset");
  }

  @Test
  void the_internal_renderer_endpoint_is_redacted_too() {
    String safe = InstagramFailureReason.sanitize(
        "[Instagram Lab] render call failed: 500 on POST http://localhost:3001/api/internal/ig/render");

    assertThat(safe).doesNotContain("localhost:3001");
    assertThat(safe).contains("[Instagram Lab] render call failed");
  }

  @Test
  void metas_error_code_and_subcode_survive_verbatim() {
    // The whole point of showing the reason: an expired token and a rate-limit ceiling are told
    // apart by these numbers.
    String raw = "(#190) Error validating access token: Session has expired (subcode 463)";

    assertThat(InstagramFailureReason.sanitize(raw)).isEqualTo(raw);
  }

  @Test
  void a_pathological_message_is_truncated() {
    String safe = InstagramFailureReason.sanitize("x".repeat(5000));

    assertThat(safe).hasSize(InstagramFailureReason.MAX_LENGTH);
    assertThat(safe).endsWith("…");
  }

  @Test
  void a_null_or_blank_message_becomes_a_readable_reason_rather_than_a_null_column() {
    assertThat(InstagramFailureReason.sanitize(null)).isNotBlank();
    assertThat(InstagramFailureReason.sanitize("   ")).isNotBlank();
  }
}
