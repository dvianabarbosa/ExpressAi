package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WebhookSignaturesTest {

  @Test
  void matchesKnownHmacSha256Vector() {
    // openssl dgst -sha256 -hmac 'whsec_test' over '1700000000.{"id":"d1","type":"order.paid"}'
    String signature = WebhookSignatures.sign(
        "whsec_test", 1700000000L, "{\"id\":\"d1\",\"type\":\"order.paid\"}");
    assertThat(signature)
        .isEqualTo("sha256=4e24b99bcc45d309cb9906f4b30835938bad1d92eccfe4596d7f3aed55d3f62a");
  }

  @Test
  void signatureChangesWithSecretTimestampAndBody() {
    String base = WebhookSignatures.sign("s1", 100L, "body");
    assertThat(WebhookSignatures.sign("s2", 100L, "body")).isNotEqualTo(base);
    assertThat(WebhookSignatures.sign("s1", 101L, "body")).isNotEqualTo(base);
    assertThat(WebhookSignatures.sign("s1", 100L, "body2")).isNotEqualTo(base);
    assertThat(WebhookSignatures.sign("s1", 100L, "body")).isEqualTo(base);
  }
}
