package com.expressai.external.google;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
class GoogleClientConfig {

  @Bean
  RestClient googleOAuthRestClient(
      @Value("${expressai.google.oauth.token-endpoint:https://oauth2.googleapis.com}") String baseUrl,
      RestClient.Builder builder) {
    return builder.baseUrl(baseUrl).build();
  }

  @Bean
  RestClient googleCalendarRestClient(
      @Value("${expressai.google.calendar.base-url:https://www.googleapis.com/calendar/v3}") String baseUrl,
      RestClient.Builder builder) {
    return builder.baseUrl(baseUrl).build();
  }

  @Bean
  RestClient googleGmailRestClient(
      @Value("${expressai.google.gmail.base-url:https://gmail.googleapis.com/gmail/v1}") String baseUrl,
      RestClient.Builder builder) {
    return builder.baseUrl(baseUrl).build();
  }
}
