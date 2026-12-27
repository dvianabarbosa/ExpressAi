package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.TestChatUseCase.Command;
import com.expressai.application.port.in.TestChatUseCase.RateLimited;
import com.expressai.application.port.in.TestChatUseCase.Replied;
import com.expressai.application.port.in.TestChatUseCase.Role;
import com.expressai.application.port.in.TestChatUseCase.SpendCapReached;
import com.expressai.application.port.in.TestChatUseCase.Turn;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.AssistantProposal.Kind;
import com.expressai.domain.entity.AssistantProposal.Status;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Spec assistant-test-chat, one test per scenario the service owns. */
class TestChatServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
  private static final UserId OWNER = UserId.of("u_owner");
  private static final BotId BOT_ID = BotId.of("b_luna");

  private final AssistantProposalRepository proposals = mock(AssistantProposalRepository.class);
  private final BotRepository bots = mock(BotRepository.class);
  private final AiGateway ai = mock(AiGateway.class);
  private final Clock clock = mock(Clock.class);
  private final List<Bot> contextAskedFor = new ArrayList<>();
  private final CustomerTurnContext.Source source = (bot, now) -> {
    contextAskedFor.add(bot);
    return business(bot.personality());
  };
  private TestChatService service;

  @BeforeEach
  void setUp() {
    // No channel at all: never attached to WhatsApp or Instagram.
    Bot bot = Bot.create(BOT_ID, OWNER, "Luna", "Hair salon in Castelló, open 9 to 20.", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    service = new TestChatService(bots, ai, source, clock, proposals);
  }

  private static CustomerTurnContext business(String personality) {
    return new CustomerTurnContext(
        personality, List.of(), List.of(), Optional.empty(),
        Optional.empty(), null, List.of(), false, null, null, null, "MENU: corte 15€", null,
        false, false, true, false, "BUSINESS PROFILE: Luna");
  }

  private Command say(String message) {
    return new Command(OWNER, BOT_ID, List.of(), message);
  }

  @Test
  void anAssistantWithNoChannelAnswersFromItsBusinessContext() {
    when(ai.processMessage(any())).thenReturn(new AiResult("Abrimos de 9 a 20.", List.of()));

    var result = service.reply(new Command(OWNER, BOT_ID,
        List.of(new Turn(Role.CUSTOMER, "Hola"), new Turn(Role.ASSISTANT, "¡Hola! ¿Qué tal?")),
        "¿Qué horario tenéis?"));

    assertThat(result).isEqualTo(new Replied("Abrimos de 9 a 20."));
    ArgumentCaptor<AiRequest> cap = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(cap.capture());
    AiRequest sent = cap.getValue();
    assertThat(sent.userMessage()).isEqualTo("¿Qué horario tenéis?");
    assertThat(sent.personality()).isEqualTo("Hair salon in Castelló, open 9 to 20.");
    assertThat(sent.businessProfile()).isEqualTo("BUSINESS PROFILE: Luna");
    assertThat(sent.appointmentsEnabled()).isTrue();
    assertThat(sent.menuContext()).startsWith("MENU: corte 15€").contains("TEST MODE");
    assertThat(sent.history()).extracting(m -> m.role())
        .containsExactly(MessageRole.USER, MessageRole.ASSISTANT);
    // A first-time customer: nothing per-customer rides along.
    assertThat(sent.customerMemoryContext()).isNull();
    assertThat(sent.referralOrderPending()).isFalse();
    assertThat(sent.mealPlannerContext()).isNull();
    verify(bots, never()).save(any());
  }

  @Test
  void anOversizedMessageIsRejectedWithoutAModelCall() {
    assertThatThrownBy(() -> service.reply(say("a".repeat(2_500))))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(ai);
  }

  @Test
  void aBlankMessageIsRejected() {
    assertThatThrownBy(() -> service.reply(say("   ")))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(ai);
  }

  @Test
  void onlyTheLast20PriorMessagesAreSentAndEachIsCapped() {
    when(ai.processMessage(any())).thenReturn(new AiResult("ok", List.of()));
    List<Turn> history = new ArrayList<>();
    for (int i = 0; i < 25; i++) {
      history.add(new Turn(i % 2 == 0 ? Role.CUSTOMER : Role.ASSISTANT, "m" + i));
    }
    history.add(new Turn(Role.CUSTOMER, "x".repeat(3_000)));

    service.reply(new Command(OWNER, BOT_ID, history, "y"));

    ArgumentCaptor<AiRequest> cap = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(cap.capture());
    var sent = cap.getValue().history();
    assertThat(sent).hasSize(20);
    assertThat(sent.get(0).content()).isEqualTo("m6");
    assertThat(sent.get(19).content()).hasSize(2_000);
  }

  @Test
  void the31stMessageIn10MinutesIsRefusedWithoutAModelCall() {
    when(ai.processMessage(any())).thenReturn(new AiResult("ok", List.of()));
    for (int i = 0; i < 30; i++) {
      assertThat(service.reply(say("hola " + i))).isInstanceOf(Replied.class);
    }

    var refused = service.reply(say("one more"));

    assertThat(refused).isInstanceOf(RateLimited.class);
    assertThat(((RateLimited) refused).retryAfterSeconds()).isBetween(1L, 600L);
    verify(ai, times(30)).processMessage(any());

    // Ten minutes later the window has moved on.
    when(clock.now()).thenReturn(NOW.plusSeconds(601));
    assertThat(service.reply(say("again"))).isInstanceOf(Replied.class);
  }

  @Test
  void overTheSpendCapNoModelCallIsMade() {
    service.setSpendGuard(botId -> true);

    assertThat(service.reply(say("hola"))).isInstanceOf(SpendCapReached.class);
    verifyNoInteractions(ai);
  }

  @Test
  void anOwnKeyOverTheAllowanceStillAnswers() {
    service.setSpendGuard(new com.expressai.application.spend.SpendGuard() {
      @Override public boolean platformCapReached(String botId) { return true; }
      @Override public boolean canSpend(String botId, com.expressai.domain.enums.AiProvider p) {
        return true;
      }
    });
    when(ai.processMessage(any())).thenReturn(new AiResult("Con mi clave.", List.of()));

    assertThat(service.reply(say("hola"))).isEqualTo(new Replied("Con mi clave."));
  }

  @Test
  void aRefusalDuringTheCallIsTheSameAnswerAsTheCheck() {
    when(ai.processMessage(any())).thenThrow(new com.expressai.application.spend.SpendCapReachedException("b1",
        com.expressai.domain.enums.AiProvider.ANTHROPIC));

    assertThat(service.reply(say("hola"))).isInstanceOf(SpendCapReached.class);
  }

  @Test
  void theModelCallIsAttributedToTheAssistant() {
    AtomicReference<Optional<String>> seen = new AtomicReference<>();
    when(ai.processMessage(any())).thenAnswer(inv -> {
      seen.set(SpendAttribution.currentBotId());
      return new AiResult("ok", List.of());
    });

    service.reply(say("hola"));

    assertThat(seen.get()).contains(BOT_ID.value());
    assertThat(SpendAttribution.currentBotId()).isEmpty();
  }

  @Test
  void aPaymentToolCallIsStubbedAndNothingIsCreated() {
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(
        new ToolCall("create_order_checkout", Map.of("items", List.of())))));
    when(ai.processWithToolResults(any(), anyList()))
        .thenReturn("En una conversación real te enviaría el enlace de pago.");

    var result = service.reply(say("Quiero pagar un corte"));

    assertThat(result)
        .isEqualTo(new Replied("En una conversación real te enviaría el enlace de pago."));
    ArgumentCaptor<List<ToolResult>> results = ArgumentCaptor.captor();
    verify(ai).processWithToolResults(any(), results.capture());
    assertThat(results.getValue()).singleElement().satisfies(r -> {
      assertThat(r.name()).isEqualTo("create_order_checkout");
      assertThat(r.result()).startsWith("TEST MODE").contains("NOT run");
    });
    verify(bots, never()).save(any());
  }

  @Test
  void aHandoffIsStubbedAndNoConversationIsPaused() {
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(
        new ToolCall("request_human_handoff", Map.of("reason", "wants a person")),
        new ToolCall("remember_customer_fact", Map.of("key", "name", "value", "Ana")))));
    when(ai.processWithToolResults(any(), anyList())).thenReturn("Una persona te atendería.");

    service.reply(say("Quiero hablar con una persona"));

    ArgumentCaptor<List<ToolResult>> results = ArgumentCaptor.captor();
    verify(ai).processWithToolResults(any(), results.capture());
    assertThat(results.getValue()).extracting(ToolResult::result)
        .allSatisfy(r -> assertThat(r).startsWith("TEST MODE"));
    verify(bots, never()).save(any());
  }

  @Test
  void anotherAccountGetsNotFoundAndNoModelCall() {
    assertThatThrownBy(() -> service.reply(
            new Command(UserId.of("u_stranger"), BOT_ID, List.of(), "hola")))
        .isInstanceOf(BotNotFoundException.class);
    verifyNoInteractions(ai);
    assertThat(contextAskedFor).isEmpty();
  }

  @Test
  void aFailedModelCallIsUnavailableNotAnError() {
    when(ai.processMessage(any())).thenThrow(new IllegalStateException("provider down"));

    assertThat(service.reply(say("hi"))).isInstanceOf(com.expressai.application.port.in.TestChatUseCase.Unavailable.class);
  }

  @Test
  void aHistoryTurnWithNoTextIsSkipped() {
    when(ai.processMessage(any())).thenReturn(new AiResult("ok", List.of()));

    service.reply(new Command(OWNER, BOT_ID,
        List.of(new Turn(Role.CUSTOMER, null), new Turn(Role.ASSISTANT, "hello")), "y"));

    ArgumentCaptor<AiRequest> cap = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(cap.capture());
    assertThat(cap.getValue().history()).extracting(m -> m.content()).containsExactly("hello");
  }

  private void proposal(BotId bot, Kind kind, Status status, Instant expiry) {
    when(proposals.findById("p")).thenReturn(Optional.of(new AssistantProposal("p", bot,
        ConversationId.of("thread"), kind, Map.of("result", "Close at six"), "summary",
        status, NOW, expiry, null)));
  }

  @Test
  void previewIsDetachedAndToolsAreStillStubbed() {
    Bot live = bots.findById(BOT_ID).orElseThrow();
    live.setTimezone("America/New_York", NOW);
    proposal(BOT_ID, Kind.EDIT_INSTRUCTIONS, Status.PENDING, NOW.plusSeconds(5));
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(
        new ToolCall("any_future_action", Map.of()))));
    when(ai.processWithToolResults(any(), anyList())).thenReturn("Example");
    try (var outer = SpendAttribution.forBot("outer")) {
      assertThat(service.reply(new Command(OWNER, BOT_ID, List.of(), "Friday?", "p")))
          .isEqualTo(new Replied("Example"));
      assertThat(SpendAttribution.currentBotId()).contains("outer");
    }
    Bot copy = contextAskedFor.getFirst();
    assertThat(copy).isNotSameAs(live);
    assertThat(copy.isPreview()).isTrue();
    assertThat(copy.timezone()).isEqualTo(live.timezone());
    ArgumentCaptor<AiRequest> request = ArgumentCaptor.captor();
    ArgumentCaptor<List<ToolResult>> stubs = ArgumentCaptor.captor();
    verify(ai).processWithToolResults(request.capture(), stubs.capture());
    assertThat(request.getValue().personality()).isEqualTo("Close at six");
    assertThat(stubs.getValue().getFirst().result()).contains("NOT run");
    assertThat(live.personality()).startsWith("Hair salon");
    verify(bots, never()).save(any());
  }

  @Test
  void checksOwnershipThenKindBotAndPendingStateBeforeAdmission() {
    Command preview = new Command(OWNER, BOT_ID, List.of(), "Friday?", "p");
    assertThatThrownBy(() -> service.reply(new Command(UserId.of("other"), BOT_ID, List.of(),
        "hi", "p"))).isInstanceOf(BotNotFoundException.class);
    verifyNoInteractions(proposals);
    assertThatThrownBy(() -> service.reply(preview)).isInstanceOf(AssistantNotFoundException.class);
    proposal(BotId.of("foreign"), Kind.EDIT_INSTRUCTIONS, Status.EXECUTED, NOW);
    assertThatThrownBy(() -> service.reply(preview)).isInstanceOf(AssistantNotFoundException.class);
    proposal(BOT_ID, Kind.CHANGE_SETTINGS, Status.PENDING, NOW.plusSeconds(1));
    assertThatThrownBy(() -> service.reply(preview)).isInstanceOf(AssistantNotFoundException.class);
    for (Status status : Status.values()) {
      proposal(BOT_ID, Kind.RESTORE_INSTRUCTIONS, status, NOW);
      String code = status == Status.EXPIRED || status == Status.PENDING
          ? "proposal_expired" : "proposal_decided";
      assertThatThrownBy(() -> service.reply(preview)).isInstanceOfSatisfying(
          AssistantConflictException.class, ex -> assertThat(ex.code()).isEqualTo(code));
    }
    proposal(BOT_ID, Kind.RESTORE_INSTRUCTIONS, Status.PENDING, NOW.plusSeconds(1));
    verifyNoInteractions(ai);
    when(ai.processMessage(any())).thenReturn(new AiResult("ok", List.of()));
    for (int i = 0; i < 29; i++) assertThat(service.reply(say("hi"))).isInstanceOf(Replied.class);
    assertThat(service.reply(preview)).isInstanceOf(Replied.class);
    assertThat(service.reply(say("hi"))).isInstanceOf(RateLimited.class);
  }

  @Test
  void ownerExamplesUseTheSameSpendCheckAndRateWindowAsTheBrowser() {
    var runner = new com.expressai.application.service.support.InstructionPreview(service);
    var question = Map.<String, Object>of("proposalId", "p", "questions", List.of("Friday?"));
    Bot bot = bots.findById(BOT_ID).orElseThrow();
    bot.setLanguage("en", NOW);
    proposal(BOT_ID, Kind.EDIT_INSTRUCTIONS, Status.PENDING, NOW.plusSeconds(60));
    service.setSpendGuard(id -> true);
    assertThat(runner.run(bot, question, OwnerAgentService.TURN_BUDGET)).contains("allowance");
    verifyNoInteractions(ai);
    service.setSpendGuard(id -> false);
    when(ai.processMessage(any())).thenAnswer(inv -> {
      assertThat(SpendAttribution.currentBotId()).contains(BOT_ID.value());
      return new AiResult("Six", List.of());
    });
    try (var outer = SpendAttribution.forBot("outer")) {
      // The refused example above was admitted first, like any other test message.
      for (int i = 0; i < 28; i++) service.reply(say("hi"));
      assertThat(runner.run(bot, question, OwnerAgentService.TURN_BUDGET)).contains("Six");
      assertThat(runner.run(bot, question, OwnerAgentService.TURN_BUDGET)).contains("rate limit");
      assertThat(SpendAttribution.currentBotId()).contains("outer");
    }
    verify(ai, times(29)).processMessage(any());
    verify(bots, never()).save(any());
  }
}
