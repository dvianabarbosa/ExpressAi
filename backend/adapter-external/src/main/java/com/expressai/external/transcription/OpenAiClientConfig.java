package com.expressai.external.transcription;

import com.expressai.external.http.HttpClientTimeoutsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
class OpenAiClientConfig {

  @Bean
  RestClient openAiRestClient(
      @Value("${expressai.ai.openai.base-url:https://api.openai.com}") String baseUrl,
      @Value("${expressai.ai.openai.connect-timeout-ms:5000}") long connectTimeoutMs,
      // Audio upload + transcription of a voice note can outlast the global 30s default.
      @Value("${expressai.ai.openai.read-timeout-ms:60000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }
}
