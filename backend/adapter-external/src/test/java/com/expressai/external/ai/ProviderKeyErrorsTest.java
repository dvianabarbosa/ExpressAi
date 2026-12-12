package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

class ProviderKeyErrorsTest {

  private static Optional<AiKeyFailureReason> classify(AiProvider p, int status, String body) {
    return ProviderKeyErrors.classify(p, status, body);
  }

  @Test
  void anthropicKeyFailures() {
    assertThat(classify(AiProvider.ANTHROPIC, 401, "{}")).contains(AiKeyFailureReason.INVALID_KEY);
    assertThat(classify(AiProvider.ANTHROPIC, 403, "{}")).contains(AiKeyFailureReason.PERMISSION);
    assertThat(classify(AiProvider.ANTHROPIC, 400,
        "{\"error\":{\"message\":\"Your Credit Balance is too low\"}}"))
        .contains(AiKeyFailureReason.NO_CREDIT);
  }

  @Test
  void openAiKeyFailures() {
    assertThat(classify(AiProvider.OPENAI, 401, "{}")).contains(AiKeyFailureReason.INVALID_KEY);
    assertThat(classify(AiProvider.OPENAI, 429, "{\"error\":{\"code\":\"insufficient_quota\"}}"))
        .contains(AiKeyFailureReason.NO_CREDIT);
  }

  @Test
  void geminiKeyFailures() {
    assertThat(classify(AiProvider.GEMINI, 400, "{\"error\":{\"reason\":\"API_KEY_INVALID\"}}"))
        .contains(AiKeyFailureReason.INVALID_KEY);
    assertThat(classify(AiProvider.GEMINI, 403, "{}")).contains(AiKeyFailureReason.PERMISSION);
  }

  @Test
  void transientProviderErrorsAreNotKeyFailures() {
    for (AiProvider p : AiProvider.values()) {
      assertThat(classify(p, 500, "overloaded")).isEmpty();
      assertThat(classify(p, 502, null)).isEmpty();
      assertThat(classify(p, 503, "{}")).isEmpty();
      assertThat(classify(p, 529, "overloaded_error")).isEmpty();
      assertThat(classify(p, 404, "{}")).isEmpty();
    }
  }

  @Test
  void aRateLimitThatIsNotAboutQuotaIsNotAKeyFailure() {
    assertThat(classify(AiProvider.ANTHROPIC, 429, "rate_limit_error")).isEmpty();
    assertThat(classify(AiProvider.OPENAI, 429, "{\"error\":{\"code\":\"rate_limit_exceeded\"}}"))
        .isEmpty();
    assertThat(classify(AiProvider.GEMINI, 429, "RESOURCE_EXHAUSTED")).isEmpty();
  }

  /** Task 3.4: a key failure never leaves the key in a log line or an exception message, even
   *  when the provider's own error text echoes it (OpenAI's does, partly masked). */
  @Test
  void aKeyFailureNeverLogsOrThrowsTheKey() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    Logger logger = (Logger) LoggerFactory.getLogger(ProviderKeyErrors.class);
    ListAppender<ILoggingEvent> logs = new ListAppender<>();
    logs.start();
    logger.addAppender(logs);
    try (var scope = SpendAttribution.forBot("b1")) {
      var credential = credentials.resolve(AiProvider.OPENAI);

      assertThatThrownBy(() -> ProviderKeyErrors.call(AiProvider.OPENAI, credentials, credential,
          () -> {
            throw HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "Unauthorized",
                new HttpHeaders(),
                ("{\"error\":{\"message\":\"Incorrect API key provided: "
                    + RecordingCredentials.OWNER_KEY + "\"}}").getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
          }))
          .isInstanceOf(AiKeyUnavailableException.class)
          .hasMessageNotContaining(RecordingCredentials.OWNER_KEY)
          .hasNoCause();
    } finally {
      logger.detachAppender(logs);
    }

    assertThat(logs.list).isNotEmpty();
    for (ILoggingEvent event : logs.list) {
      assertThat(event.getFormattedMessage()).doesNotContain(RecordingCredentials.OWNER_KEY)
          .doesNotContain("Incorrect API key");
      assertThat(event.getThrowableProxy()).isNull();
    }
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }

  @Test
  void aBadRequestThatIsNotAboutTheKeyIsNotAKeyFailure() {
    assertThat(classify(AiProvider.ANTHROPIC, 400, "max_tokens is too large")).isEmpty();
    assertThat(classify(AiProvider.GEMINI, 400, "invalid argument")).isEmpty();
    assertThat(classify(AiProvider.OPENAI, 400, null)).isEmpty();
  }
}
