package com.expressai.external.whatsapp;

import com.expressai.external.http.HttpClientTimeoutsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
class WabaClientConfig {

  @Bean
  RestClient wabaGraphRestClient(
      @Value("${expressai.whatsapp.waba.graph-base-url:https://graph.facebook.com}") String baseUrl,
      @Value("${expressai.whatsapp.waba.access-token}") String accessToken,
      @Value("${expressai.whatsapp.waba.connect-timeout-ms:5000}") long connectTimeoutMs,
      // Graph API message sends answer in low seconds; 15s bounds the reply leg of the
      // webhook thread more tightly than the global 30s default.
      @Value("${expressai.whatsapp.waba.read-timeout-ms:15000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("Authorization", "Bearer " + accessToken)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** Used to pull the binary media body from the lookaside URL returned by Graph API.
   *  Same Bearer token; no base URL because the URL is absolute and provided per-request.
   *  Media downloads (voice notes) keep the global 30s read timeout from
   *  {@link com.expressai.external.http.HttpClientTimeoutsConfig}. */
  @Bean
  RestClient wabaMediaRestClient(
      @Value("${expressai.whatsapp.waba.access-token}") String accessToken,
      RestClient.Builder builder) {
    return builder.defaultHeader("Authorization", "Bearer " + accessToken).build();
  }
}
