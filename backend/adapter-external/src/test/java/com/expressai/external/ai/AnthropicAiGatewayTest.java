package com.expressai.external.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.expressai.application.spend.AiCredentials;
import com.expressai.application.spend.AiKeyUnavailableException;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.spend.SpendCapReachedException;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.PaidBy;
import java.util.ArrayList;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.web.client.RestClientResponseException;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.service.RequestHumanHandoffService;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

class AnthropicAiGatewayTest {

  private static final String MODEL = "claude-sonnet-4-test";

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private AiGateway gateway;
  private AnthropicAiGateway anthropic;

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.bindTo(restTemplate).build();
    RestClient client = RestClient.builder()
        .baseUrl("https://api.anthropic.test")
        .defaultHeader("anthropic-version", "2023-06-01")
        .requestFactory(restTemplate.getRequestFactory())
        .build();
    anthropic = new AnthropicAiGateway(client, MODEL);
    anthropic.setCredentials(AiCredentials.platformOnly("sk-test"));
    gateway = anthropic;
  }

  private static AiRequest simpleRequest() {
    return new AiRequest("Friendly host", List.of(), "hi", List.of(), List.of(), false, false, null);
  }

  @Test
  void anOwnerAttributedBotSendsTheOwnersKeyAndRecordsTheOwnerAsPayer() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    anthropic.setCredentials(credentials);
    List<PaidBy> paidBy = new ArrayList<>();
    anthropic.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],"
            + "\"usage\":{\"input_tokens\":5,\"output_tokens\":2}}", MediaType.APPLICATION_JSON));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThat(gateway.processMessage(simpleRequest()).reply()).isEqualTo("ok");
    }

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.OWNER);
  }

  @Test
  void anUnattributedCallSendsThePlatformKeyAndRecordsThePlatformAsPayer() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    anthropic.setCredentials(credentials);
    List<PaidBy> paidBy = new ArrayList<>();
    anthropic.setUsageMeter(usage -> paidBy.add(usage.paidBy()));
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(header("x-api-key", RecordingCredentials.PLATFORM_KEY))
        .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],"
            + "\"usage\":{\"input_tokens\":5,\"output_tokens\":2}}", MediaType.APPLICATION_JSON));

    gateway.processMessage(simpleRequest());

    server.verify();
    assertThat(paidBy).containsExactly(PaidBy.PLATFORM);
  }

  @Test
  void aRevokedOwnerKeyIsMarkedFailingAndNeverRetriedOnThePlatformKey() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    anthropic.setCredentials(credentials);
    // Exactly one request may reach the provider: a second one (the platform key) would fail the
    // mock server's expectation count.
    server.expect(ExpectedCount.once(), requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(header("x-api-key", RecordingCredentials.OWNER_KEY))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
            .body("{\"error\":{\"message\":\"invalid x-api-key\"}}")
            .contentType(MediaType.APPLICATION_JSON));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> gateway.processMessage(simpleRequest()))
          .isInstanceOf(AiKeyUnavailableException.class);
      // The next call in the same turn is refused without any provider request.
      assertThatThrownBy(() -> gateway.processMessage(simpleRequest()))
          .isInstanceOf(AiKeyUnavailableException.class);
    }

    server.verify();
    assertThat(credentials.failures).containsExactly(AiKeyFailureReason.INVALID_KEY);
  }

  @Test
  void aProviderOutageOnTheOwnersKeyDoesNotMarkItFailing() {
    RecordingCredentials credentials = RecordingCredentials.withOwnerKey();
    anthropic.setCredentials(credentials);
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    try (var scope = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> gateway.processMessage(simpleRequest()))
          .isInstanceOf(RestClientResponseException.class);
    }

    assertThat(credentials.failures).isEmpty();
  }

  @Test
  void aRefusedAllowanceMakesNoProviderRequest() {
    RecordingCredentials credentials = RecordingCredentials.platformOnly();
    credentials.refuse = true;
    anthropic.setCredentials(credentials);

    assertThatThrownBy(() -> gateway.processMessage(simpleRequest()))
        .isInstanceOf(SpendCapReachedException.class);

    server.verify();
  }

  @Test
  void theToolSummaryTurnIsNotGatedByTheAllowanceButUsesTheSameKey() {
    RecordingCredentials credentials = RecordingCredentials.platformOnly();
    credentials.refuse = true;
    anthropic.setCredentials(credentials);
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(header("x-api-key", RecordingCredentials.PLATFORM_KEY))
        .andRespond(withSuccess("{\"content\":[{\"type\":\"text\",\"text\":\"done\"}]}",
            MediaType.APPLICATION_JSON));

    String reply = gateway.processWithToolResults(simpleRequest(),
        List.of(new ToolResult("t", "r")));

    assertThat(reply).isEqualTo("done");
    assertThat(credentials.resolved).containsExactly("continue:ANTHROPIC");
  }

  @Test
  void processMessageSendsHistoryPlusUserAndReturnsTextReply() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("x-api-key", "sk-test"))
        .andExpect(header("anthropic-version", "2023-06-01"))
        .andExpect(jsonPath("$.model").value(MODEL))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("Friendly host")))
        .andExpect(jsonPath("$.system[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.messages").isArray())
        .andExpect(jsonPath("$.messages.length()").value(3))
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content").value("hi"))
        .andExpect(jsonPath("$.messages[1].role").value("assistant"))
        // Last prior turn carries the conversation-cache breakpoint (content is now a block list).
        .andExpect(jsonPath("$.messages[1].content[0].text").value("hello"))
        .andExpect(jsonPath("$.messages[1].content[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.messages[2].role").value("user"))
        .andExpect(jsonPath("$.messages[2].content").value("what's up?"))
        // request_human_handoff and remember_customer_fact are unconditional — offered even with
        // nothing else configured.
        .andExpect(jsonPath("$.tools.length()").value(2))
        .andExpect(jsonPath("$.tools[0].name").value("request_human_handoff"))
        .andExpect(jsonPath("$.tools[1].name").value("remember_customer_fact"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"all good!\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    AiResult result = gateway.processMessage(new AiRequest(
        "Friendly host",
        List.of(message(MessageRole.USER, "hi"), message(MessageRole.ASSISTANT, "hello")),
        "what's up?",
        List.of(),
        List.of(),
        false,
        false,
        null));

    assertThat(result.reply()).isEqualTo("all good!");
    assertThat(result.toolCalls()).isEmpty();
  }

  @Test
  void businessProfileRidesInTheCachedSystemPrefixRightAfterThePersonality() {
    // The businessProfile argument itself carries a "- website:" line so this test is pinned to
    // that argument, not to the unrelated knowledge-document filename (also "website: ...") that
    // rides later in the same prompt under REFERENCE DOCUMENTS — a prior version of this test
    // asserted on that filename and would have passed even with businessProfile never appended.
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString(
            "Friendly host")))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString(
            "BUSINESS PROFILE (authoritative facts")))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString(
            "- address: C/ Major 12, 12001 Castelló")))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString(
            "- website: https://ana.example")))
        .andExpect(request -> {
          // Ordering: the BUSINESS PROFILE block must land right after the personality and
          // before the (cached, later) REFERENCE DOCUMENTS section — not merely appear somewhere.
          String body = ((MockClientHttpRequest) request).getBodyAsString();
          int personalityIdx = body.indexOf("Friendly host");
          int profileIdx = body.indexOf("BUSINESS PROFILE (authoritative facts");
          int referenceDocsIdx = body.indexOf("REFERENCE DOCUMENTS:");
          assertThat(personalityIdx).isGreaterThanOrEqualTo(0);
          assertThat(profileIdx).isGreaterThan(personalityIdx);
          assertThat(referenceDocsIdx).isGreaterThan(profileIdx);
        })
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "Friendly host", List.of(), "hola", List.of(),
        List.of(new AiGateway.TextKnowledge("website: https://ana.example", "We cook.")),
        false, false, null, List.of(), false, null, null, null, null,
        false, false, false, false, false, null, List.of(),
        "BUSINESS PROFILE (authoritative facts about the business you represent):\n"
            + "- name: Ana\n- address: C/ Major 12, 12001 Castelló\n"
            + "- website: https://ana.example"));
  }

  @Test
  void anAbsentBusinessProfileLeavesThePromptUnchanged() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.not(Matchers.containsString(
            "BUSINESS PROFILE"))))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest("Friendly host", List.of(), "hola", List.of(), List.of(),
        false, false, null));
  }

  @Test
  void volatileTimeContextRidesAtEndOfMessagesNotInTheCachedSystemPrefix() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        // The system prompt is now a single cached block and must NOT contain the per-message
        // clock — otherwise it would invalidate the prompt cache every turn.
        .andExpect(jsonPath("$.system[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.not(Matchers.containsString("TIME CONTEXT"))))
        .andExpect(jsonPath("$.system[1]").doesNotExist())
        // The volatile clock now rides as the final block of the current user turn, after every
        // cache breakpoint, so it cannot bust any cached prefix — and it is itself uncached.
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content[1].text")
            .value(Matchers.containsString("TIME CONTEXT")))
        .andExpect(jsonPath("$.messages[0].content[1].text")
            .value(Matchers.containsString("now 14:30")))
        .andExpect(jsonPath("$.messages[0].content[1].cache_control").doesNotExist())
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p", List.of(), "remind me later", List.of(), List.of(), false, false, null,
        List.of(), true, "now 14:30"));
  }

  @Test
  void conversationHistoryIsCachedAndVolatileContextStaysOutOfTheCachedPrefix() {
    // The Mi'u case: a multi-turn order conversation that also has volatile per-turn context.
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.system[1]").doesNotExist())
        // The last prior turn carries the breakpoint — the whole conversation prefix is cached...
        .andExpect(jsonPath("$.messages[1].role").value("assistant"))
        .andExpect(jsonPath("$.messages[1].content[0].text").value("¿que quieres pedir?"))
        .andExpect(jsonPath("$.messages[1].content[0].cache_control.type").value("ephemeral"))
        // ...while the volatile clock rides after it on the current turn, uncached, so it cannot
        // bust that cached prefix on the next turn.
        .andExpect(jsonPath("$.messages[2].role").value("user"))
        .andExpect(jsonPath("$.messages[2].content[0].text").value("y el postre?"))
        .andExpect(jsonPath("$.messages[2].content[1].text")
            .value(Matchers.containsString("now 14:30")))
        .andExpect(jsonPath("$.messages[2].content[1].cache_control").doesNotExist())
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p",
        List.of(
            message(MessageRole.USER, "hola"),
            message(MessageRole.ASSISTANT, "¿que quieres pedir?")),
        "y el postre?",
        List.of(), List.of(), false, false, null,
        List.of(), true, "now 14:30"));
  }

  @Test
  void calendarToolsAreIncludedWhenCalendarEnabled() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.tools[?(@.name=='check_calendar')]").exists())
        .andExpect(jsonPath("$.tools[?(@.name=='create_event')]").exists())
        .andExpect(jsonPath("$.tools[?(@.name=='send_email')]").doesNotExist())
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p", List.of(), "schedule a meeting", List.of(), List.of(), true, false, null));
  }

  @Test
  void gmailToolIncludedWithDefaultRecipientHintInSystemPrompt() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.tools[?(@.name=='send_email')]").exists())
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("ops@example.com")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p", List.of(), "email the team", List.of(), List.of(), false, true, "ops@example.com"));
  }

  @Test
  void webSearchToolEmittedWhenKnowledgeDomainsSupplied() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.tools[?(@.name=='web_search')]").exists())
        .andExpect(jsonPath("$.tools[?(@.name=='web_search')].type")
            .value(Matchers.contains("web_search_20250305")))
        .andExpect(jsonPath("$.tools[?(@.name=='web_search')].allowed_domains[*]")
            .value(Matchers.containsInAnyOrder("docs.example.com", "api.example.com")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p", List.of(), "lookup", List.of("docs.example.com", "api.example.com"),
        List.of(), false, false, null));
  }

  @Test
  void toolUseBlocksAreReturnedAsToolCallsAndWebSearchIsSkipped() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andRespond(withSuccess(
            "{\"content\":["
                + "{\"type\":\"text\",\"text\":\"sure\"},"
                + "{\"type\":\"tool_use\",\"id\":\"t1\",\"name\":\"create_event\","
                + "  \"input\":{\"title\":\"X\",\"date\":\"2026-05-01\","
                + "             \"startTime\":\"10:00\",\"endTime\":\"11:00\"}},"
                + "{\"type\":\"tool_use\",\"id\":\"t2\",\"name\":\"web_search\","
                + "  \"input\":{\"query\":\"foo\"}}"
                + "]}",
            MediaType.APPLICATION_JSON));

    AiResult result = gateway.processMessage(new AiRequest(
        "p", List.of(), "schedule X tomorrow at 10", List.of(), List.of(), true, false, null));

    assertThat(result.reply()).isEqualTo("sure");
    assertThat(result.toolCalls()).hasSize(1);
    assertThat(result.toolCalls().get(0).name()).isEqualTo("create_event");
    assertThat(result.toolCalls().get(0).args())
        .containsEntry("title", "X")
        .containsEntry("date", "2026-05-01");
  }

  @Test
  void processWithToolResultsReusesCachedSystemAndForbidsFurtherToolCalls() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        // Follow-up reuses the SAME cached stable system prefix as the initial turn...
        .andExpect(jsonPath("$.system[0].cache_control.type").value("ephemeral"))
        // ...sends the same tool schemas (so the tools+system cache hits)...
        .andExpect(jsonPath("$.tools[?(@.name=='create_event')]").exists())
        // ...but forbids further tool calls so the model always returns a text summary.
        .andExpect(jsonPath("$.tool_choice.type").value("none"))
        .andExpect(jsonPath("$.messages.length()").value(4))
        .andExpect(jsonPath("$.messages[0].content").value("hi"))
        .andExpect(jsonPath("$.messages[1].content[0].text").value("schedule X"))
        // Regression: the per-turn directives (time context etc.) the initial turn carried must
        // ride into the tool-results follow-up too — now intrinsic, derived from the same request.
        .andExpect(jsonPath("$.messages[1].content[1].text")
            .value(Matchers.containsString("now 14:30")))
        .andExpect(jsonPath("$.messages[2].role").value("assistant"))
        .andExpect(jsonPath("$.messages[2].content")
            .value(Matchers.containsString("create_event: created")))
        .andExpect(jsonPath("$.messages[3].role").value("user"))
        .andExpect(content().string(Matchers.containsString("summarize")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"Done — meeting created.\"}]}",
            MediaType.APPLICATION_JSON));

    String reply = gateway.processWithToolResults(
        new AiRequest(
            "p", List.of(message(MessageRole.USER, "hi")), "schedule X",
            List.of(), List.of(), true, false, null,
            List.of(), true, "now 14:30"),
        List.of(new ToolResult("create_event", "created")));

    assertThat(reply).isEqualTo("Done — meeting created.");
  }

  @Test
  void manualAssistantTurnsArePrefixedAndSystemPromptIncludesHandoverNote() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("HUMAN HANDOVER CONTEXT")))
        .andExpect(jsonPath("$.messages.length()").value(4))
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content").value("hi"))
        .andExpect(jsonPath("$.messages[1].role").value("assistant"))
        .andExpect(jsonPath("$.messages[1].content").value("hello"))
        .andExpect(jsonPath("$.messages[2].role").value("assistant"))
        // Last prior turn (the manual reply) carries the conversation-cache breakpoint.
        .andExpect(jsonPath("$.messages[2].content[0].text")
            .value("[Human operator]: working on your order"))
        .andExpect(jsonPath("$.messages[2].content[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.messages[3].role").value("user"))
        .andExpect(jsonPath("$.messages[3].content").value("thanks!"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"You're welcome!\"}]}",
            MediaType.APPLICATION_JSON));

    AiResult result = gateway.processMessage(new AiRequest(
        "Friendly host",
        List.of(
            message(MessageRole.USER, "hi"),
            message(MessageRole.ASSISTANT, "hello"),
            manualMessage("working on your order")),
        "thanks!",
        List.of(),
        List.of(),
        false,
        false,
        null));

    assertThat(result.reply()).isEqualTo("You're welcome!");
  }

  @Test
  void historyWithoutManualRepliesOmitsHandoverNote() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.not(Matchers.containsString("HUMAN HANDOVER CONTEXT"))))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p",
        List.of(message(MessageRole.USER, "hi"), message(MessageRole.ASSISTANT, "hello")),
        "what's up?",
        List.of(),
        List.of(),
        false,
        false,
        null));
  }

  @Test
  void handoffNoteHistoryTriggersTheDisclaimerSoTheModelDoesNotMistakeItForCustomerSpeech() {
    // F2 fix: RequestHumanHandoffService prefixes the trace with its HANDOFF_NOTE_MARKER (a
    // USER-role message, since it doubles as the unread signal) — without a disclaimer, a resumed
    // model reads that back as if the customer had just said "why we handed off", which they
    // didn't.
    //
    // F4: the marker used to build this test's fixture message is imported from
    // RequestHumanHandoffService rather than hardcoded as a second copy of the literal — the same
    // constant AnthropicAiGateway now imports for containsHandoffNote(). That's what makes this
    // test fail if the two ever come apart: a hardcoded literal here would keep matching
    // AnthropicAiGateway's own (equally hardcoded) copy even after a real-world drift, since both
    // would silently agree on the wrong string together.
    String marker = RequestHumanHandoffService.HANDOFF_NOTE_MARKER;
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.containsString("HUMAN HANDOFF NOTE")))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.containsString(marker)))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p",
        List.of(message(MessageRole.USER, marker + " (WHATSAPP) Quiere hablar con una persona")),
        "¿alguien me atiende?",
        List.of(),
        List.of(),
        false,
        false,
        null));
  }

  @Test
  void historyWithoutAHandoffNoteOmitsTheDisclaimer() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.not(Matchers.containsString("HUMAN HANDOFF NOTE"))))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p",
        List.of(message(MessageRole.USER, "hi"), message(MessageRole.ASSISTANT, "hello")),
        "what's up?",
        List.of(),
        List.of(),
        false,
        false,
        null));
  }

  private static Message message(MessageRole role, String content) {
    return Message.of(
        MessageId.of("m_" + role + "_" + content.hashCode()),
        ConversationId.of("c_test"),
        role,
        content,
        Instant.parse("2026-04-28T10:00:00Z"));
  }

  private static Message manualMessage(String content) {
    return Message.of(
        MessageId.of("m_manual_" + content.hashCode()),
        ConversationId.of("c_test"),
        MessageRole.ASSISTANT,
        content,
        Instant.parse("2026-04-28T10:00:00Z"),
        true);
  }

  private static final byte[] JPEG_BYTES = "JPEG".getBytes(StandardCharsets.UTF_8);
  private static final String JPEG_BASE64 = "SlBFRw==";

  private static Message imageMessage(String id, String content, MessageRole role) {
    return Message.withMedia(
        MessageId.of(id),
        ConversationId.of("c_test"),
        role,
        content,
        Instant.parse("2026-01-01T10:00:00Z"),
        false,
        MessageMediaType.IMAGE,
        "image/jpeg",
        null,
        "bot-1/chat-media/" + id + ".jpg");
  }

  /** Full canonical AiRequest — the back-compat constructors stop short of {@code images}. */
  private static AiRequest requestWithImages(
      List<Message> history, String userMessage, List<AiGateway.InboundImage> images) {
    return new AiRequest(
        "p", history, userMessage, List.of(), List.of(), false, false, null,
        List.of(), false, null, null, null, null,
        false, false, false, false, false, null, images);
  }

  @Test
  void inboundImageRendersAsBase64BlockInsideItsHistoryMessage() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content[0].type").value("image"))
        .andExpect(jsonPath("$.messages[0].content[0].source.type").value("base64"))
        .andExpect(jsonPath("$.messages[0].content[0].source.media_type").value("image/jpeg"))
        .andExpect(jsonPath("$.messages[0].content[0].source.data").value(JPEG_BASE64))
        .andExpect(jsonPath("$.messages[0].content[1].type").value("text"))
        .andExpect(jsonPath("$.messages[0].content[1].text").value("[Imagen]"))
        // The last history message carries the cache breakpoint: cache_control rides the TEXT
        // block, so the image sits INSIDE the cached prefix and re-reads at ~10% on follow-ups.
        .andExpect(jsonPath("$.messages[0].content[1].cache_control.type").value("ephemeral"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"Es una foto de tu pedido.\"}]}",
            MediaType.APPLICATION_JSON));

    AiResult result = gateway.processMessage(requestWithImages(
        List.of(imageMessage("m-img-1", "[Imagen]", MessageRole.USER)),
        "¿qué ves?",
        List.of(new AiGateway.InboundImage("m-img-1", "image/jpeg", JPEG_BYTES))));

    assertThat(result.reply()).isEqualTo("Es una foto de tu pedido.");
    server.verify();
  }

  @Test
  void historyMessageWithoutAMatchingImageStaysPlainText() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.messages[0].content[0].type").value("text"))
        .andExpect(jsonPath("$.messages[0].content[0].text").value("hola"))
        .andExpect(jsonPath("$.messages[0].content[0].cache_control.type").value("ephemeral"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(requestWithImages(
        List.of(message(MessageRole.USER, "hola")), "y el postre?", List.of()));

    server.verify();
  }

  @Test
  void assistantMessageNeverCarriesAnImageBlock() {
    // Anthropic accepts image blocks on user turns. An operator's outbound attachment must never
    // be rendered as one, even if an id happens to match.
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.messages[0].role").value("assistant"))
        .andExpect(jsonPath("$.messages[0].content[0].type").value("text"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(requestWithImages(
        List.of(imageMessage("m-out-1", "[Imagen]", MessageRole.ASSISTANT)),
        "hola",
        List.of(new AiGateway.InboundImage("m-out-1", "image/jpeg", JPEG_BYTES))));

    server.verify();
  }

  @Test
  void systemPromptTellsTheModelItCanSeeAttachedPhotos() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("you CAN see them")))
        .andExpect(jsonPath("$.system[0].text").value(
            Matchers.containsString("unable to see images")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p", List.of(), "hola", List.of(), List.of(), false, false, null));

    server.verify();
  }

  @Test
  void ownerPhoneTurnsAreSerializedAsTheBusinessSpeakingNotAsTheCustomer() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("HUMAN HANDOVER CONTEXT")))
        .andExpect(jsonPath("$.messages.length()").value(3))
        .andExpect(jsonPath("$.messages[0].role").value("user"))
        .andExpect(jsonPath("$.messages[0].content").value("hola"))
        .andExpect(jsonPath("$.messages[1].role").value("assistant"))
        // Last history turn, so it carries the conversation-cache breakpoint and its content is
        // a one-element array rather than a plain string.
        .andExpect(jsonPath("$.messages[1].content[0].text")
            .value("[Human operator]: voy en 5 min"))
        .andExpect(jsonPath("$.messages[1].content[0].cache_control.type").value("ephemeral"))
        .andExpect(jsonPath("$.messages[2].role").value("user"))
        .andExpect(jsonPath("$.messages[2].content").value("vale"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}", MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "p",
        List.of(
            message(MessageRole.USER, "hola"),
            message(MessageRole.OWNER, "voy en 5 min")),
        "vale",
        List.of(),
        List.of(),
        false,
        false,
        null));

    server.verify();
  }

  @Test
  void rememberCustomerFactToolIsAlwaysOffered() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.tools[?(@.name=='remember_customer_fact')]").exists())
        .andExpect(jsonPath("$.tools[?(@.name=='remember_customer_fact')].input_schema.properties.facts.type")
            .value("array"))
        .andExpect(jsonPath("$.system[0].text").value(Matchers.containsString("CUSTOMER MEMORY:")))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.containsString("Never claim to have remembered or forgotten")))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest("Friendly host", List.of(), "hola", List.of(), List.of(),
        false, false, null));
  }

  @Test
  void customerMemorySectionRidesInTheTrailingBlockNotTheCachedPrefix() {
    String section = "CUSTOMER MEMORY: facts this customer stated in earlier conversations.\n"
        + "- delivery address: Calle Alicante 18, 3B";
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(jsonPath("$.system[0].text")
            .value(Matchers.not(Matchers.containsString("Calle Alicante 18"))))
        .andExpect(jsonPath("$.messages[0].content[0].text").value("hola"))
        .andExpect(jsonPath("$.messages[0].content[1].text")
            .value(Matchers.containsString("CUSTOMER MEMORY:")))
        .andExpect(jsonPath("$.messages[0].content[1].text")
            .value(Matchers.containsString("- delivery address: Calle Alicante 18, 3B")))
        .andExpect(jsonPath("$.messages[0].content[1].cache_control").doesNotExist())
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "Friendly host", List.of(), "hola", List.of(), List.of(),
        false, false, null, List.of(), false, null, null, null, null,
        false, false, false, false, false, null, List.of(), null,
        section));
  }

  @Test
  void noCustomerMemoryMeansNoTrailingBlockAtAll() {
    server.expect(requestTo("https://api.anthropic.test/v1/messages"))
        // With no volatile context of any kind the current turn is a plain string, as before.
        .andExpect(jsonPath("$.messages[0].content").value("hola"))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(new AiRequest(
        "Friendly host", List.of(), "hola", List.of(), List.of(),
        false, false, null, List.of(), false, null, null, null, null,
        false, false, false, false, false, null, List.of(), null,
        null));
  }

  @Test
  void aSupervisorNoteOnlyAppendsToTheUncachedTrailingBlockAndNoNoteChangesNothing() {
    String memory = "CUSTOMER MEMORY: facts.\n- name: Marta";
    String note = "SUPERVISOR NOTE (private): apologise first";
    AiRequest plain = new AiRequest(
        "Friendly host", List.of(), "hola", List.of(), List.of(),
        false, false, null, List.of(), false, null, null, null, null,
        false, false, false, false, false, null, List.of(), null, memory);
    List<String> bodies = new java.util.ArrayList<>();
    server.expect(org.springframework.test.web.client.ExpectedCount.times(3),
            requestTo("https://api.anthropic.test/v1/messages"))
        .andExpect(request ->
            bodies.add(((MockClientHttpRequest) request).getBodyAsString()))
        .andRespond(withSuccess(
            "{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}],\"stop_reason\":\"end_turn\"}",
            MediaType.APPLICATION_JSON));

    gateway.processMessage(plain);
    gateway.processMessage(plain.withSupervisorNoteContext(null));
    gateway.processMessage(plain.withSupervisorNoteContext(note));

    assertThat(bodies.get(1)).isEqualTo(bodies.get(0));
    // Byte for byte: the note is the only difference, and it follows the memory block.
    assertThat(bodies.get(2).replace("\\n\\n" + note, "")).isEqualTo(bodies.get(0));
    assertThat(bodies.get(2)).contains("- name: Marta\\n\\n" + note);
    assertThat(bodies.get(2).substring(0, bodies.get(2).indexOf("\"messages\"")))
        .doesNotContain("SUPERVISOR NOTE");
  }
}
