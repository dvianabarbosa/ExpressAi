package com.expressai.external.feed;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HttpDailyValueFeedGatewayTest {

  @Test
  void rejectsNonHttpSchemes() {
    assertThat(HttpDailyValueFeedGateway.isAllowed("ftp://example.com/x")).isFalse();
    assertThat(HttpDailyValueFeedGateway.isAllowed("file:///etc/passwd")).isFalse();
    assertThat(HttpDailyValueFeedGateway.isAllowed("not-a-url")).isFalse();
  }

  @Test
  void rejectsLoopbackPrivateAndMetadataHosts() {
    assertThat(HttpDailyValueFeedGateway.isAllowed("http://127.0.0.1/x")).isFalse();
    assertThat(HttpDailyValueFeedGateway.isAllowed("http://[::1]/x")).isFalse();
    assertThat(HttpDailyValueFeedGateway.isAllowed("http://10.0.0.5/x")).isFalse();
    assertThat(HttpDailyValueFeedGateway.isAllowed("http://10.9.8.7/x")).isFalse();
    // AWS/GCP instance metadata endpoint (link-local) must be blocked.
    assertThat(HttpDailyValueFeedGateway.isAllowed("http://169.254.169.254/latest/meta-data"))
        .isFalse();
  }

  @Test
  void allowsPublicHttps() {
    assertThat(HttpDailyValueFeedGateway.isAllowed("https://8.8.8.8/today")).isTrue();
  }
}
