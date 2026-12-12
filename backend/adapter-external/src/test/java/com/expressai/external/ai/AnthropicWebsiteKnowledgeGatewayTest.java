package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.WebsiteKnowledgeException;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class AnthropicWebsiteKnowledgeGatewayTest {

  private static final String URL = "https://api.anthropic.test/v1/messages";

  private MockRestServiceServer server;
  private AnthropicWebsiteKnowledgeGateway gateway;

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.anthropic.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    gateway = new AnthropicWebsiteKnowledgeGateway(client, "claude-sonnet-5");
  }

  @Test
  void asksForFourFetchesInTheBotLanguageAndConcatenatesTextBlocks() {
    server.expect(requestTo(URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.model").value("claude-sonnet-5"))
        .andExpect(jsonPath("$.tools.length()").value(1))
        .andExpect(jsonPath("$.tools[0].type").value("web_fetch_20260209"))
        .andExpect(jsonPath("$.tools[0].max_uses").value(4))
        .andExpect(jsonPath("$.system").value(Matchers.containsString("NO_CONTENT")))
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("https://ana.example")))
        .andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("Casa Ejemplo")))
        .andExpect(jsonPath("$.messages[0].content").value(Matchers.containsString("es")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"server_tool_use\",\"id\":\"s1\",\"name\":\"web_fetch\",\"input\":{}},"
                + "{\"type\":\"text\",\"text\":\"OFERTA\\n- Menú semanal\"},"
                + "{\"type\":\"text\",\"text\":\"\\nHORARIO\\n- L-V 9-17\"}],"
                + "\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    String brief = gateway.fetchBrief("https://ana.example", "es", "Casa Ejemplo");

    assertThat(brief).isEqualTo("OFERTA\n- Menú semanal\nHORARIO\n- L-V 9-17");
  }

  @Test
  void noContentAnswerBecomesAnException() {
    server.expect(requestTo(URL)).andRespond(withSuccess(
        "{\"content\":[{\"type\":\"text\",\"text\":\"NO_CONTENT\\nsite returned 404\"}],\"stop_reason\":\"end_turn\"}",
        MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.fetchBrief("https://ana.example", "es", "Ana"))
        .isInstanceOf(WebsiteKnowledgeException.class)
        .hasMessageContaining("site returned 404");
  }

  @Test
  void emptyAnswerBecomesAnException() {
    server.expect(requestTo(URL)).andRespond(withSuccess(
        "{\"content\":[],\"stop_reason\":\"end_turn\"}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> gateway.fetchBrief("https://ana.example", "es", "Ana"))
        .isInstanceOf(WebsiteKnowledgeException.class)
        .hasMessageContaining("empty");
  }

  @Test
  void providerErrorBecomesAnExceptionNotAStackTrace() {
    server.expect(requestTo(URL)).andRespond(withServerError());

    assertThatThrownBy(() -> gateway.fetchBrief("https://ana.example", "es", "Ana"))
        .isInstanceOf(WebsiteKnowledgeException.class)
        .hasMessageContaining("provider");
  }

  @Test
  void aPausedTurnIsResumedOnceWithTheTurnReplayedVerbatim() {
    server.expect(requestTo(URL)).andRespond(withSuccess(
        "{\"content\":[{\"type\":\"server_tool_use\",\"id\":\"s1\",\"name\":\"web_fetch\",\"input\":{\"url\":\"https://ana.example\"}}],"
            + "\"stop_reason\":\"pause_turn\",\"container\":{\"id\":\"c_1\"}}",
        MediaType.APPLICATION_JSON));
    server.expect(requestTo(URL))
        .andExpect(jsonPath("$.container").value("c_1"))
        .andExpect(jsonPath("$.messages.length()").value(2))
        .andExpect(jsonPath("$.messages[1].role").value("assistant"))
        .andExpect(jsonPath("$.messages[1].content[0].type").value("server_tool_use"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"brief\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    assertThat(gateway.fetchBrief("https://ana.example", "es", "Ana")).isEqualTo("brief");
  }
}
