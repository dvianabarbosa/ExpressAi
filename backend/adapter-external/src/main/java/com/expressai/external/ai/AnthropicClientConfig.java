package com.expressai.external.ai;

import com.expressai.external.http.HttpClientTimeoutsConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
class AnthropicClientConfig {

  @Bean
  RestClient anthropicRestClient(
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String baseUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String version,
      @Value("${expressai.ai.anthropic.connect-timeout-ms:5000}") long connectTimeoutMs,
      // Non-streaming completions with max_tokens 4096 can run tens of seconds; the read timeout
      // must sit above the slowest legitimate reply but still bound a hung connection.
      @Value("${expressai.ai.anthropic.read-timeout-ms:60000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("anthropic-version", version)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** The same Anthropic host for the owner admin agent, whose turns are structurally slower
   *  than a customer reply: adaptive thinking plus the server-side web searches and page fetches
   *  all resolve INSIDE one non-streaming request, which the chat client's 60s ceiling cut off
   *  — the owner got silence, then still timed out at 150s until the tool caps came down. The ceiling here is deliberately not generous: an owner
   *  turn runs on the burst worker, and application.yml pins worst-case turn duration below
   *  RunPendingAiTurnService's 300s TICK_JOIN_TIMEOUT or the row is reclaimed and answered
   *  twice. {@code OwnerAgentService.TURN_BUDGET} (50s) bounds when a new round may START, so
   *  this timeout is the other half of that sum: 50 + 240 = 290s, and the two must keep
   *  totalling under 300s. */
  @Bean
  RestClient ownerAdminAnthropicRestClient(
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String baseUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String version,
      @Value("${expressai.ai.anthropic.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.ai.anthropic.owner-admin-read-timeout-ms:240000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("anthropic-version", version)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** The same Anthropic host with a longer read timeout, for {@link
   *  AnthropicInstagramCreativeGateway} only. A Lab brief is one non-streaming completion whose
   *  budget is {@code max_tokens} 16384 — adaptive thinking spends from that same budget on
   *  claude-opus-5 — so a 10-slide carousel can legitimately run past the chat client's 60s
   *  ceiling. It runs on the Lab's background worker (the stuck-row sweeper is the outer bound),
   *  so a generous read timeout costs nothing on any request thread; the chat gateway keeps the
   *  tight 60s that suits per-message traffic. */
  @Bean
  RestClient instagramLabAnthropicRestClient(
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String baseUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String version,
      @Value("${expressai.ai.anthropic.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.instagram-lab.anthropic-read-timeout-ms:240000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("anthropic-version", version)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** The reading sub-agent's client: it runs inside an owner turn's 50s budget. */
  @Bean
  RestClient readerAnthropicRestClient(
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String baseUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String version,
      @Value("${expressai.ai.anthropic.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.ai.anthropic.reader-read-timeout-ms:30000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("anthropic-version", version)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** The website-brief gateway's client. A brief is one request that runs four page fetches
   *  inside it, on a background executor, so it gets its own read ceiling instead of the chat
   *  client's 60s. */
  @Bean
  RestClient websiteKnowledgeAnthropicRestClient(
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String baseUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String version,
      @Value("${expressai.ai.anthropic.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.ai.anthropic.website-knowledge-read-timeout-ms:120000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("anthropic-version", version)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** TypeSafe's Jev (System One), for {@link TypeSafeClaimVerificationGateway}. One short {@code
   *  Choice} request per report — no completion-length tuning like the reasoning-model clients
   *  above, the default connect/read bounds are enough for a judgment call. An unset api-key
   *  sends an empty bearer token and TypeSafe rejects the request; that failure is exactly what
   *  {@code ClaimAnnotator} treats as "send unannotated" (best-effort), so it fails safe rather
   *  than needing a separate configured/unconfigured branch here. */
  @Bean
  RestClient typesafeRestClient(
      @Value("${expressai.typesafe.base-url:https://api.typesafe.ai}") String baseUrl,
      @Value("${expressai.typesafe.api-key:}") String apiKey,
      @Value("${expressai.typesafe.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.typesafe.read-timeout-ms:15000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .defaultHeader("Authorization", "Bearer " + apiKey)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }

  /** Gemini's image-generation host, for {@link GeminiImageGenerationGateway}. Unlike {@code
   *  anthropicRestClient}, the API key travels per-request as the {@code x-goog-api-key} header
   *  (Gemini's convention) rather than a default header here, since an unconfigured key must fail
   *  fast in the gateway rather than silently sending an empty header on every call. Decorative
   *  image generation is a single call per post render, so the default 5s/30s connect/read bound
   *  is enough — no need for Anthropic's longer completion-tuned read timeout. */
  @Bean
  RestClient geminiRestClient(
      @Value("${expressai.instagram-lab.gemini-base-url:https://generativelanguage.googleapis.com}")
          String baseUrl,
      @Value("${expressai.instagram-lab.gemini-connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${expressai.instagram-lab.gemini-read-timeout-ms:30000}") long readTimeoutMs,
      RestClient.Builder builder) {
    return builder
        .baseUrl(baseUrl)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(connectTimeoutMs, readTimeoutMs))
        .build();
  }
}
