package com.expressai.external.http;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;

/**
 * Bounded connect/read timeouts for every {@link org.springframework.web.client.RestClient} built
 * from the shared auto-configured builder. Inbound WhatsApp messages are processed synchronously on
 * the Tomcat request thread, so an upstream that never answers would otherwise pin that thread
 * forever — enough hung calls exhaust the pool and take the whole backend down.
 *
 * <p>Clients whose calls legitimately run long (Anthropic completions, OpenAI transcription)
 * override the read timeout in their own config; everything else inherits these defaults.
 */
@Configuration
public class HttpClientTimeoutsConfig {

  @Bean
  RestClientCustomizer timeoutRestClientCustomizer(
      @Value("${expressai.http.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.http.read-timeout-ms:30000}") long readTimeoutMs) {
    return builder -> builder.requestFactory(requestFactory(connectTimeoutMs, readTimeoutMs));
  }

  /** Shared factory so per-client overrides use the same detection logic as the default. */
  public static ClientHttpRequestFactory requestFactory(long connectTimeoutMs, long readTimeoutMs) {
    return ClientHttpRequestFactoryBuilder.detect()
        .build(
            ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofMillis(connectTimeoutMs))
                .withReadTimeout(Duration.ofMillis(readTimeoutMs)));
  }
}
