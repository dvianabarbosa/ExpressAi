package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.port.out.InstagramCreativeGateway.BriefRequest;
import com.expressai.application.port.out.OwnerAiGateway.Request;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.PaidBy;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/** The owner-admin, website-knowledge and Instagram Lab Anthropic gateways take their key per
 *  request from {@code AiCredentials} (spec ai-provider-keys): the owner's for an attributed bot
 *  that has one, never the platform's after the owner's key is refused. */
class AnthropicGatewaysOwnerKeyTest {

  private static final String URL = "https://api.anthropic.test/v1/messages";
  private static final String OK = "{\"content\":[{\"type\":\"text\",\"text\":\"hello\"}],"
      + "\"stop_reason\":\"end_turn\",\"usage\":{\"input_tokens\":4,\"output_tokens\":2}}";

  private MockRestServiceServer server;
  private RestClient client;
  private final RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
  private final List<PaidBy> paidBy = new ArrayList<>();

  @BeforeEach
  void setUp() {
    RestTemplate restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    client = RestClient.builder()
        .baseUrl("https://api.anthropic.test")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
  }

  private void expectOwnerKeyAnswer() {
    server.expect(requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));
  }

  private void expectOneRevokedOwnerKeyRequest() {
    server.expect(ExpectedCount.once(), requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"error\":{\"message\":\"invalid x-api-key\"}}"));
  }

  // ── Owner admin ─────────────────────────────────────────────────────────────

  private AnthropicOwnerAdminGateway ownerAdmin() {
    var gateway = new AnthropicOwnerAdminGateway(client, "claude-sonnet-5");
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    return gateway;
  }

  @Test
  void ownerAdminSendsTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    expectOwnerKeyAnswer();

    try (var scope = SpendAttribution.forBot("b1")) {
      ownerAdmin().process(new Request("ctx", List.of(), "hi", true));
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.OWNER);
  }

  @Test
  void ownerAdminNeverRetriesARevokedOwnerKeyOnThePlatformKey() {
    expectOneRevokedOwnerKeyRequest();

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> ownerAdmin().process(new Request("ctx", List.of(), "hi", true)))
          .isInstanceOf(AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }

  @Test
  void ownerAdminUsesThePlatformKeyForAnUnattributedCall() {
    server.expect(requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.PLATFORM_KEY))
        .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

    ownerAdmin().process(new Request("ctx", List.of(), "hi", true));

    server.verify();
  }

  // ── Website knowledge ───────────────────────────────────────────────────────

  private AnthropicWebsiteKnowledgeGateway websiteKnowledge() {
    var gateway = new AnthropicWebsiteKnowledgeGateway(client, "claude-sonnet-5");
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    return gateway;
  }

  @Test
  void websiteKnowledgeSendsTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    expectOwnerKeyAnswer();

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThat(websiteKnowledge().fetchBrief("https://ana.example", "es", "Ana"))
          .isEqualTo("hello");
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.OWNER);
  }

  @Test
  void websiteKnowledgeNeverRetriesARevokedOwnerKeyOnThePlatformKey() {
    expectOneRevokedOwnerKeyRequest();

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> websiteKnowledge().fetchBrief("https://ana.example", "es", "Ana"))
          .isInstanceOf(AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }

  // ── Instagram Lab ───────────────────────────────────────────────────────────

  private static final String BRIEF = "{\"content\":[{\"type\":\"text\",\"text\":"
      + "\"{\\\"template_key\\\":\\\"offer-card\\\",\\\"palette\\\":\\\"signal-green\\\","
      + "\\\"headline\\\":\\\"Postre nuevo\\\",\\\"body\\\":\\\"Pide antes de las 11:30\\\","
      + "\\\"caption\\\":\\\"Hoy toca postre.\\\",\\\"hashtags\\\":[\\\"#benicassim\\\"]}\"}],"
      + "\"usage\":{\"input_tokens\":4,\"output_tokens\":2}}";

  private static final BriefRequest BRIEF_REQUEST = new BriefRequest(
      "Casa Ejemplo", "Cocina casera.", "es", "postre nuevo", "Hoy: lentejas.", List.of());

  private AnthropicInstagramCreativeGateway instagramLab() {
    var gateway = new AnthropicInstagramCreativeGateway(client, "claude-opus-5", new ObjectMapper());
    gateway.setCredentials(credentials);
    gateway.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    return gateway;
  }

  @Test
  void instagramLabSendsTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    server.expect(requestTo(URL))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess(BRIEF, MediaType.APPLICATION_JSON));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThat(instagramLab().generate(BRIEF_REQUEST).templateKey()).isEqualTo("offer-card");
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.OWNER);
  }

  @Test
  void instagramLabNeverRetriesARevokedOwnerKeyOnThePlatformKey() {
    expectOneRevokedOwnerKeyRequest();

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> instagramLab().generate(BRIEF_REQUEST))
          .isInstanceOf(AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }
}
