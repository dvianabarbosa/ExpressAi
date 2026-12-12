package com.expressai.external.instagram;

import com.expressai.external.http.HttpClientTimeoutsConfig;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** RestClients for the Instagram Platform. Unlike {@code wabaGraphRestClient} there is NO default
 *  Authorization header: Instagram tokens are per connected account, supplied per request. */
@Configuration
class InstagramClientConfig {

  /** Messaging + profile + token refresh host ({@code graph.instagram.com}). */
  @Bean
  RestClient instagramGraphRestClient(
      @Value("${expressai.instagram.graph-base-url:https://graph.instagram.com}") String baseUrl,
      @Value("${expressai.instagram.connect-timeout-ms:5000}") long connectTimeoutMs,
      // DM sends answer in low seconds, like WhatsApp's; 15s bounds the webhook reply leg.
      @Value("${expressai.instagram.read-timeout-ms:15000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** OAuth code-exchange host ({@code api.instagram.com}) — only used during Business Login. */
  @Bean
  RestClient instagramOauthRestClient(
      @Value("${expressai.instagram.api-base-url:https://api.instagram.com}") String baseUrl,
      @Value("${expressai.instagram.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.instagram.read-timeout-ms:15000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** Instagram Lab's render endpoint on the Next.js web container ({@code localhost:3001} in
   *  production — the three containers share a network namespace). A wedged Chromium must fail
   *  the generate rather than park a backend thread, so this gets its own short read timeout
   *  rather than inheriting the default 30s from {@link HttpClientTimeoutsConfig}. */
  @Bean
  RestClient instagramRenderRestClient(
      @Value("${expressai.instagram-lab.render-url:http://localhost:3001/api/internal/ig/render}")
          String renderUrl,
      @Value("${expressai.instagram.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.instagram-lab.render-timeout-ms:15000}") long readTimeoutMs,
      RestClient.Builder builder) {
    // NOT the shared detected factory: this endpoint is plain http on the shared network
    // namespace, and the JDK HttpClient the detected factory wraps defaults to HTTP/2 — which
    // over cleartext means an h2c Upgrade request. The Next.js server on the other side answers
    // an unexpected Upgrade by dropping the socket ("HTTP/1.1 header parser received no bytes"),
    // so every in-cloud render died before reaching the route. The tunnel-era HTTPS path
    // negotiated the protocol properly via ALPN, which is why this never bit until rendering
    // moved onto localhost. HTTP/1.1 is forced here and only here; the HTTPS clients above keep
    // the shared factory.
    JdkClientHttpRequestFactory factory =
        new JdkClientHttpRequestFactory(renderHttpClient(connectTimeoutMs));
    factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
    return builder.baseUrl(renderUrl).requestFactory(factory).build();
  }

  /** Package-private so the test can pin the HTTP/1.1 choice — MockRestServiceServer bypasses
   *  the transport entirely and would never catch a protocol-negotiation regression. */
  static HttpClient renderHttpClient(long connectTimeoutMs) {
    return HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofMillis(connectTimeoutMs))
        .build();
  }
}
