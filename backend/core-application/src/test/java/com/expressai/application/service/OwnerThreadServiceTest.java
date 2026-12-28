package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.OwnerThreadUseCase;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OwnerThreadServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final WhatsappJid DASH = WhatsappJid.ofDashboard("b-1");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private PendingAiTurnRepository pendingTurns;
  @Mock private AssistantProposalRepository proposals;
  @Mock private OwnerActionLogRepository actionLog;
  @Mock private OwnerThreadMessenger messenger;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private final AtomicReference<Conversation> stored = new AtomicReference<>();
  private OwnerThreadService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    bot = Bot.create(BOT_ID, OWNER, "Luna", "p", NOW.minusSeconds(86400));
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(ids.newId()).thenReturn("id-1", "id-2", "id-3", "id-4");
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(conversations.findByBotIdAndJid(BOT_ID, DASH))
        .thenAnswer(inv -> Optional.ofNullable(stored.get()));
    lenient().when(conversations.save(any())).thenAnswer(inv -> {
      stored.set(inv.getArgument(0));
      return inv.getArgument(0);
    });
    // The dashboard half of the real messenger: the bubble is appended and the thread saved.
    lenient().doAnswer(inv -> {
      Conversation thread = inv.getArgument(1);
      thread.appendAssistantMessage(MessageId.of("greeting-" + thread.messages().size()),
          inv.getArgument(2), inv.getArgument(3),
          Boolean.TRUE.equals(inv.getArgument(4)) ? MessageOrigin.PROACTIVE : null, inv.getArgument(5));
      conversations.save(thread);
      return null;
    }).when(messenger).post(any(), any(), any(), any(), anyBoolean(), any());
    service = new OwnerThreadService(bots, conversations,
        new OwnerThreads(conversations, ids, clock), pendingTurns, proposals, actionLog,
        messenger, ids, clock, 3, 12);
  }

  /** The greeting claim succeeds once per thread, like the compare-and-set it stands for. */
  private void greetingClaimable() {
    AtomicBoolean claimed = new AtomicBoolean();
    lenient().when(conversations.claimOwnerGreeting(any(), any()))
        .thenAnswer(inv -> claimed.compareAndSet(false, true));
  }

  private Conversation whatsappAdminThread() {
    Conversation thread = Conversation.start(ConversationId.of("c-wa"), BOT_ID,
        WhatsappJid.of("34670111222@s.whatsapp.net"), NOW.minusSeconds(3600));
    thread.markOwnerAdmin();
    thread.rememberFact("closing day", "Monday", NOW.minusSeconds(3600));
    return thread;
  }

  @Test
  void firstOpenCreatesTheThreadAndCopiesTheLiveAdminMemoryOnce() {
    bot.linkAdminPhone("34670111222", NOW.minusSeconds(3600));
    when(conversations.findAllByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(List.of(whatsappAdminThread()));

    String first = service.view(OWNER, BOT_ID, null).conversationId();
    String second = service.view(OWNER, BOT_ID, null).conversationId();

    assertThat(second).isEqualTo(first);
    assertThat(stored.get().isOwnerAdmin()).isTrue();
    assertThat(stored.get().customerMemory().orElseThrow().facts())
        .extracting(f -> f.value()).containsExactly("Monday");
    verify(conversations, times(1)).save(any());
    verify(conversations, times(1)).findAllByBotIdAndKind(any(), any());
  }

  @Test
  void aBotWithNoWhatsappAdminThreadOpensWithEmptyMemory() {
    service.view(OWNER, BOT_ID, null);

    assertThat(stored.get().customerMemory()).isEmpty();
    verify(conversations, never()).findAllByBotIdAndKind(any(), any());
  }

  @Test
  void sendStoresTheMessageAndQueuesTheTurn() {
    service.send(OWNER, BOT_ID, "  how many messages? ");

    assertThat(stored.get().messages()).extracting(m -> m.content())
        .containsExactly("how many messages?");
    verify(pendingTurns).enqueue(eq(stored.get().id()), eq(BOT_ID), eq(NOW), any(), any());
    assertThat(service.view(OWNER, BOT_ID, null).working()).isTrue();
  }

  @Test
  void typingTheExactNameOnlyMarksTheConfirmationAndNeverQueuesATurn() {
    var thread = Conversation.startDashboard(ConversationId.of("dashboard"), BOT_ID, DASH, NOW);
    stored.set(thread);
    var clear = AssistantProposal.pending("p", BOT_ID, thread.id(),
        AssistantProposal.Kind.DASHBOARD_ACTION, Map.of("action", "clear_conversations"),
        "clear", NOW.minusSeconds(30));
    when(proposals.findPendingByThread(thread.id())).thenReturn(List.of(clear));
    assertThat(service.send(OWNER, BOT_ID, "/clear luna").origin()).isEmpty();
    assertThat(service.send(OWNER, BOT_ID, "/clear Luna").origin()).contains(MessageOrigin.DELETE_NAME);
    verify(pendingTurns, never()).enqueue(any(), any(), any(), any(), any());
    verify(proposals, never()).decide(any(), any(), any());
  }

  @Test
  void aProactivePostAfterTheQuestionDoesNotCloseIt() {
    service.send(OWNER, BOT_ID, "question");
    stored.get().appendAssistantMessage(MessageId.of("p-1"), "report", NOW.plusSeconds(1),
        com.expressai.domain.enums.MessageOrigin.PROACTIVE);

    assertThat(service.view(OWNER, BOT_ID, null).working()).isTrue();
  }

  @Test
  void blankAndOverLongMessagesAreRefused() {
    assertThatThrownBy(() -> service.send(OWNER, BOT_ID, " "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.send(OWNER, BOT_ID, "x".repeat(2001)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anotherAccountSeesNotFound() {
    assertThatThrownBy(() -> service.view(UserId.of("u-2"), BOT_ID, null))
        .isInstanceOf(BotNotFoundException.class);
    verify(conversations, never()).save(any());
  }

  @Test
  void resetClearsMemoryAndContextAndDeclinesPendingProposalsOnTheRecord() {
    service.view(OWNER, BOT_ID, null);
    stored.get().rememberFact("supplier", "Pepe", NOW);
    AssistantProposal pending = AssistantProposal.pending("p-1", BOT_ID, stored.get().id(),
        AssistantProposal.Kind.SEND_EMAIL, Map.of(), "Email to x", NOW);
    when(proposals.findPendingByThread(stored.get().id())).thenReturn(List.of(pending));
    when(proposals.decide("p-1", AssistantProposal.Status.CANCELLED, NOW)).thenReturn(true);

    service.reset(OWNER, BOT_ID);

    assertThat(stored.get().customerMemory()).isEmpty();
    assertThat(stored.get().contextCheckpointAt()).contains(NOW);
    ArgumentCaptor<OwnerActionRecord> logged = ArgumentCaptor.forClass(OwnerActionRecord.class);
    verify(actionLog).append(logged.capture());
    assertThat(logged.getValue().status()).isEqualTo(OwnerActionRecord.Status.CANCELLED);
  }

  @Test
  void aFirstVisitToAnAssistantOnNoChannelIsGreetedOnceAndReadsAsRead() {
    greetingClaimable();

    OwnerThreadUseCase.View view = service.view(OWNER, BOT_ID, null);

    assertThat(view.messages()).hasSize(1);
    Message greeting = view.messages().get(0);
    assertThat(greeting.role()).isEqualTo(MessageRole.ASSISTANT);
    assertThat(greeting.content()).contains("Luna");
    assertThat(greeting.origin()).contains(MessageOrigin.PROACTIVE);
    assertThat(greeting.actionCard()).contains(ActionCard.CONNECT_WHATSAPP);
    assertThat(view.unread()).isZero();
    assertThat(stored.get().ownerReadAt()).contains(NOW);
  }

  @Test
  void theGreetingSpeaksTheBotsLanguage() {
    greetingClaimable();
    bot.setLanguage("en", NOW);

    assertThat(service.view(OWNER, BOT_ID, null).messages().get(0).content())
        .startsWith("Hi! I'm Luna");
  }

  @Test
  void aSecondViewDoesNotGreetAgain() {
    greetingClaimable();

    service.view(OWNER, BOT_ID, null);
    OwnerThreadUseCase.View second = service.view(OWNER, BOT_ID, null);

    assertThat(second.messages()).hasSize(1);
    verify(messenger, times(1)).post(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  void aLostClaimPostsNoGreeting() {
    // Another tab won the compare-and-set a moment ago.
    when(conversations.claimOwnerGreeting(any(), any())).thenReturn(false);

    assertThat(service.view(OWNER, BOT_ID, null).messages()).isEmpty();
    verify(messenger, never()).post(any(), any(), any(), any(), anyBoolean(), any());
  }

  @Test
  void anAssistantWithWhatsappIsNotGreeted() {
    greetingClaimable();
    bot.attachWhatsappPhoneNumber("pn-1", "+34 600 000 000", NOW);

    assertThat(service.view(OWNER, BOT_ID, null).messages()).isEmpty();
    verify(conversations, never()).claimOwnerGreeting(any(), any());
  }

  @Test
  void aThreadWithMessagesIsNotGreeted() {
    greetingClaimable();
    service.send(OWNER, BOT_ID, "question");

    OwnerThreadUseCase.View view = service.view(OWNER, BOT_ID, null);

    assertThat(view.messages()).extracting(m -> m.content()).containsExactly("question");
    verify(conversations, never()).claimOwnerGreeting(any(), any());
  }

  @Test
  void aResetKeepsTheGreetingAndDoesNotGreetAgain() {
    greetingClaimable();
    service.view(OWNER, BOT_ID, null);

    service.reset(OWNER, BOT_ID);
    OwnerThreadUseCase.View view = service.view(OWNER, BOT_ID, null);

    assertThat(view.messages()).hasSize(1);
    assertThat(view.messages().get(0).actionCard()).contains(ActionCard.CONNECT_WHATSAPP);
    verify(messenger, times(1)).post(any(), any(), any(), any(), anyBoolean(), any());
  }
}
