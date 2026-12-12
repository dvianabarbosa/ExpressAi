package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.TestAiKeyGateway.Outcome;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class HttpTestAiKeyGatewayTest {

  private static final String KEY = "sk-test-1234567890";

  private MockRestServiceServer server;
  private HttpTestAiKeyGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).ignoreExpectOrder(true).build();
    gateway = new HttpTestAiKeyGateway(
        client(restTemplate, "https://anthropic.test"),
        client(restTemplate, "https://openai.test"),
        client(restTemplate, "https://gemini.test"),
        "2023-06-01");
  }

  private static RestClient client(RestTemplate rt, String baseUrl) {
    return RestClient.builder().baseUrl(baseUrl).requestFactory(rt.getRequestFactory()).build();
  }

  @Test
  void anthropicChecksTheFreeModelListWithTheKeyInTheHeader() {
    server.expect(once(), requestTo("https://anthropic.test/v1/models"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("x-api-key", KEY))
        .andExpect(header("anthropic-version", "2023-06-01"))
        .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

    assertThat(gateway.test(AiProvider.ANTHROPIC, KEY)).isEqualTo(Outcome.ok());
    server.verify();
  }

  @Test
  void openAiChecksTheFreeModelListWithABearerKey() {
    server.expect(once(), requestTo("https://openai.test/v1/models"))
        .andExpect(header("Authorization", "Bearer " + KEY))
        .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

    assertThat(gateway.test(AiProvider.OPENAI, KEY)).isEqualTo(Outcome.ok());
    server.verify();
  }

  @Test
  void geminiKeepsTheKeyOutOfTheUrl() {
    server.expect(once(), requestTo("https://gemini.test/v1beta/models"))
        .andExpect(header("x-goog-api-key", KEY))
        .andRespond(withSuccess("{\"models\":[]}", MediaType.APPLICATION_JSON));

    assertThat(gateway.test(AiProvider.GEMINI, KEY)).isEqualTo(Outcome.ok());
    server.verify();
  }

  @Test
  void aRefusedKeyIsRejectedWithTheReasonForEachProvider() {
    server.expect(requestTo("https://anthropic.test/v1/models")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
    server.expect(requestTo("https://openai.test/v1/models")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
    server.expect(requestTo("https://gemini.test/v1beta/models")).andRespond(
        withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}"));

    assertThat(gateway.test(AiProvider.ANTHROPIC, KEY))
        .isEqualTo(Outcome.rejected(AiKeyFailureReason.INVALID_KEY));
    assertThat(gateway.test(AiProvider.OPENAI, KEY))
        .isEqualTo(Outcome.rejected(AiKeyFailureReason.INVALID_KEY));
    assertThat(gateway.test(AiProvider.GEMINI, KEY))
        .isEqualTo(Outcome.rejected(AiKeyFailureReason.INVALID_KEY));
  }

  @Test
  void aForbiddenKeyIsRejectedForPermission() {
    server.expect(requestTo("https://openai.test/v1/models")).andRespond(withStatus(HttpStatus.FORBIDDEN));

    assertThat(gateway.test(AiProvider.OPENAI, KEY))
        .isEqualTo(Outcome.rejected(AiKeyFailureReason.PERMISSION));
  }

  @Test
  void aProviderErrorOrRateLimitIsUnreachableNotARejection() {
    server.expect(requestTo("https://anthropic.test/v1/models")).andRespond(withServerError());
    server.expect(requestTo("https://openai.test/v1/models"))
        .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

    assertThat(gateway.test(AiProvider.ANTHROPIC, KEY)).isEqualTo(Outcome.unreachable());
    assertThat(gateway.test(AiProvider.OPENAI, KEY)).isEqualTo(Outcome.unreachable());
  }

  @Test
  void aTransportFailureIsUnreachable() {
    server.expect(requestTo("https://gemini.test/v1beta/models"))
        .andRespond(request -> { throw new java.io.IOException("connection reset"); });

    assertThat(gateway.test(AiProvider.GEMINI, KEY)).isEqualTo(Outcome.unreachable());
  }
}
