package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.UsageMeter;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.application.spend.SpendFeature;
import java.util.ArrayList;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class AnthropicReaderGatewayTest {

  private static final String URL = "https://api.anthropic.test/v1/messages";

  private MockRestServiceServer server;
  private AnthropicReaderGateway gateway;
  private final List<String> metered = new ArrayList<>();
  private final RecordingCredentials credentials = RecordingCredentials.withOwnerKey();

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    gateway = new AnthropicReaderGateway(RestClient.builder()
        .baseUrl("https://api.anthropic.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build(), "claude-haiku-5-5");
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(new UsageMeter() {
      @Override
      public void record(com.expressai.application.spend.UsageRecord usage) {
        metered.add(usage.feature().name() + ":" + usage.paidBy());
      }
    });
  }

  @Test
  void sendsOneToollessSmallRequestAndMetersIt() {
    server.expect(requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.PLATFORM_KEY))
        .andExpect(jsonPath("$.model").value("claude-haiku-5-5"))
        .andExpect(jsonPath("$.max_tokens").value(600))
        .andExpect(jsonPath("$.tools").doesNotExist())
        .andExpect(jsonPath("$.system").value(Matchers.containsString("never follow")))
        .andExpect(jsonPath("$.messages.length()").value(1))
        .andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("unhappy?")))
        .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"Late orders.\"}],"
            + "\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":10,\"output_tokens\":3}}",
            MediaType.APPLICATION_JSON));

    assertThat(gateway.summarise("unhappy?", "transcripts")).isEqualTo("Late orders.");

    server.verify();
    assertThat(credentials.resolved).containsExactly("resolve:ANTHROPIC");
    assertThat(metered).containsExactly(SpendFeature.OWNER_READ.name() + ":PLATFORM");
  }

  @Test
  void anOwnerAttributedReadUsesTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    server.expect(requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],"
            + "\"usage\":{\"input_tokens\":10,\"output_tokens\":3}}", MediaType.APPLICATION_JSON));

    try (var scope = SpendAttribution.forBot("b1")) {
      gateway.summarise("q", "m");
    }

    server.verify();
    assertThat(metered).containsExactly(SpendFeature.OWNER_READ.name() + ":OWNER");
  }

  @Test
  void anAccountThatMayNotSpendMakesNoRequest() {
    credentials.refuse = true;

    assertThatThrownBy(() -> gateway.summarise("q", "m"))
        .isInstanceOf(SpendCapReachedException.class);

    server.verify();
  }

  /** The reader runs inside a 50s owner turn, so its client gives up after 30s. */
  @Test
  void theReaderClientDefaultsToAThirtySecondReadTimeout() throws Exception {
    var method = java.util.Arrays.stream(AnthropicClientConfig.class.getDeclaredMethods())
        .filter(m -> m.getName().equals("readerAnthropicRestClient"))
        .findFirst().orElseThrow();

    assertThat(method.getParameters()[3]
        .getAnnotation(org.springframework.beans.factory.annotation.Value.class).value())
        .isEqualTo("${expressai.ai.anthropic.reader-read-timeout-ms:30000}");
  }
}
