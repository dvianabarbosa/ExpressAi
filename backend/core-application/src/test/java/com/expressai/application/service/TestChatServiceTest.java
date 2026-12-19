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
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.AiGateway.ToolResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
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

  private final BotRepository bots = mock(BotRepository.class);
  private final AiGateway ai = mock(AiGateway.class);
  private final Clock clock = mock(Clock.class);
  private final List<Bot> contextAskedFor = new ArrayList<>();
  private final CustomerTurnContext.Source source = (bot, now) -> {
    contextAskedFor.add(bot);
    return business();
  };
  private TestChatService service;

  @BeforeEach
  void setUp() {
    // No channel at all: never attached to WhatsApp or Instagram.
    Bot bot = Bot.create(BOT_ID, OWNER, "Luna", "Hair salon in Castelló, open 9 to 20.", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    service = new TestChatService(bots, ai, source, clock);
  }

  private static CustomerTurnContext business() {
    return new CustomerTurnContext(
        "Hair salon in Castelló, open 9 to 20.", List.of(), List.of(), Optional.empty(),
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
}
