package com.expressai.external.webhook;

import com.expressai.external.http.HttpClientTimeoutsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * RestClient for outbound owner-webhook POSTs. Read timeout is tightened below the shared default:
 * a slow receiver must not stall the dispatch tick — the retry/backoff loop picks the delivery up
 * again anyway.
 */
@Configuration
class WebhookDispatchClientConfig {

  @Bean
  RestClient webhookDispatchRestClient(
      RestClient.Builder builder,
      @Value("${expressai.http.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.webhooks.read-timeout-ms:10000}") long readTimeoutMs) {
    return builder
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }
}
