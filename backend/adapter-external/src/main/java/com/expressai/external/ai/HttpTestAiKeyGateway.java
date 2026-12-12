package com.expressai.external.ai;

import com.expressai.application.port.out.TestAiKeyGateway;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.external.http.HttpClientTimeoutsConfig;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Tests a key against the provider's free model-list endpoint (design D6). Its own clients carry
 *  a 10 s timeout, so a stuck provider cannot hold the owner's request. Nothing here is metered
 *  and nothing logs the key; the Gemini key travels in {@code x-goog-api-key}, never in the URL. */
@Component
public class HttpTestAiKeyGateway implements TestAiKeyGateway {

  private static final Logger log = LoggerFactory.getLogger(HttpTestAiKeyGateway.class);

  private final RestClient anthropic;
  private final RestClient openAi;
  private final RestClient gemini;
  private final String anthropicVersion;

  @Autowired
  public HttpTestAiKeyGateway(
      RestClient.Builder builder,
      @Value("${expressai.ai.anthropic.base-url:https://api.anthropic.com}") String anthropicUrl,
      @Value("${expressai.ai.anthropic.version:2023-06-01}") String anthropicVersion,
      @Value("${expressai.ai.openai.base-url:https://api.openai.com}") String openAiUrl,
      @Value("${expressai.instagram-lab.gemini-base-url:https://generativelanguage.googleapis.com}")
          String geminiUrl,
      @Value("${expressai.ai.key-test-timeout-ms:10000}") long timeoutMs) {
    this(client(builder, anthropicUrl, timeoutMs), client(builder, openAiUrl, timeoutMs),
        client(builder, geminiUrl, timeoutMs), anthropicVersion);
  }

  /** For tests: clients already bound to a mock server. */
  HttpTestAiKeyGateway(RestClient anthropic, RestClient openAi, RestClient gemini,
      String anthropicVersion) {
    this.anthropic = Objects.requireNonNull(anthropic, "anthropic");
    this.openAi = Objects.requireNonNull(openAi, "openAi");
    this.gemini = Objects.requireNonNull(gemini, "gemini");
    this.anthropicVersion = Objects.requireNonNull(anthropicVersion, "anthropicVersion");
  }

  private static RestClient client(RestClient.Builder builder, String baseUrl, long timeoutMs) {
    return builder.clone()
        .baseUrl(baseUrl)
        .requestFactory(HttpClientTimeoutsConfig.requestFactory(timeoutMs, timeoutMs))
        .build();
  }

  @Override
  public Outcome test(AiProvider provider, String apiKey) {
    try {
      switch (provider) {
        case ANTHROPIC -> anthropic.get().uri("/v1/models")
            .header("x-api-key", apiKey)
            .header("anthropic-version", anthropicVersion)
            .retrieve().toBodilessEntity();
        case OPENAI -> openAi.get().uri("/v1/models")
            .header("Authorization", "Bearer " + apiKey)
            .retrieve().toBodilessEntity();
        case GEMINI -> gemini.get().uri("/v1beta/models")
            .header("x-goog-api-key", apiKey)
            .retrieve().toBodilessEntity();
      }
      return Outcome.ok();
    } catch (RestClientResponseException ex) {
      int status = ex.getStatusCode().value();
      AiKeyFailureReason reason = ProviderKeyErrors
          .classify(provider, status, ex.getResponseBodyAsString())
          .orElse(status == 401 ? AiKeyFailureReason.INVALID_KEY
              : status == 403 ? AiKeyFailureReason.PERMISSION : null);
      if (reason != null) {
        return Outcome.rejected(reason);
      }
      log.warn("[ai-keys] {} key test got HTTP {}: no verdict", provider, status);
      return Outcome.unreachable();
    } catch (RestClientException ex) {
      log.warn("[ai-keys] {} key test failed: {}", provider, ex.getClass().getSimpleName());
      return Outcome.unreachable();
    }
  }
}
