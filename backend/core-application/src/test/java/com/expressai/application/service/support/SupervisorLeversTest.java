package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SupervisorLeversTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

  private final ConversationRepository conversations = mock(ConversationRepository.class);
  private final ActivityRepository activity = mock(ActivityRepository.class);
  private final OwnerActionLogRepository actionLog = mock(OwnerActionLogRepository.class);
  private final OwnerThreadMessenger messenger = mock(OwnerThreadMessenger.class);
  private final IdGenerator ids = mock(IdGenerator.class);
  private final Clock clock = mock(Clock.class);

  private final Bot bot =
      Bot.create(BotId.of("b_1"), UserId.of("u_1"), "Shop", "p", NOW);
  private final Conversation ownerThread = Conversation.startDashboard(
      ConversationId.of("c_dash"), bot.id(), WhatsappJid.ofDashboard("b_1"), NOW);
  private final Conversation customer = Conversation.start(ConversationId.of("c_1"), bot.id(),
      WhatsappJid.of("34600000001@s.whatsapp.net"), NOW);

  private SupervisorLevers levers;

  @BeforeEach
  void setUp() {
    levers = new SupervisorLevers(conversations, activity, actionLog,
        new OwnerThreads(conversations, ids, clock), messenger, ids);
    when(ids.newId()).thenReturn("a_1");
    when(conversations.findById(customer.id())).thenReturn(Optional.of(customer));
    when(conversations.findByBotIdAndJid(bot.id(), ownerThread.jid()))
        .thenReturn(Optional.of(ownerThread));
  }

  private String apply(String tool, String conversationId, Set<ConversationId> allowed) {
    Map<String, Object> args = new LinkedHashMap<>();
    args.put("conversation_id", conversationId);
    args.put("reason", "asked for an invoice twice");
    args.put("note", "apologise first");
    return levers.apply(bot, ownerThread, new ToolCall("t_1", tool, args), NOW, allowed);
  }

  private void nothingHappened(String result) {
    assertThat(result).startsWith("Error");
    verify(conversations, never()).save(any());
    verifyNoInteractions(actionLog, messenger);
  }

  @Test
  void everyAppliedLeverIsSavedRecordedAndPosted() {
    assertThat(apply("leave_supervisor_note", "c_1", null)).startsWith("Done");
    assertThat(customer.activeSupervisorNote(NOW)).contains("apologise first");
    assertThat(apply("flag_conversation", "c_1", null)).startsWith("Done");
    assertThat(customer.flagReason()).contains("asked for an invoice twice");
    assertThat(apply("pause_conversation", "c_1", null)).startsWith("Done");
    assertThat(customer.isBotPaused()).isTrue();
    when(activity.pausedByHandoffOrSupervisor(eq(customer.id()), any())).thenReturn(true);
    assertThat(apply("resume_conversation", "c_1", null)).startsWith("Done");
    assertThat(customer.isBotPaused()).isFalse();

    ArgumentCaptor<OwnerActionRecord> records = ArgumentCaptor.forClass(OwnerActionRecord.class);
    verify(actionLog, org.mockito.Mockito.times(4)).append(records.capture());
    assertThat(records.getAllValues()).allSatisfy(r -> {
      assertThat(r.actor()).isEqualTo(OwnerActionRecord.Actor.SUPERVISOR);
      assertThat(r.targetConversationId()).isEqualTo(customer.id());
      assertThat(r.conversationId()).isEqualTo(ownerThread.id());
      assertThat(r.summary()).contains("c_1", "34600000001", "asked for an invoice twice");
    });
    verify(messenger, org.mockito.Mockito.times(4))
        .post(eq(bot), eq(ownerThread), any(), eq(NOW), eq(true));
  }

  @Test
  void anotherAssistantsConversationIsUnknown() {
    Conversation foreign = Conversation.start(ConversationId.of("c_2"), BotId.of("b_2"),
        WhatsappJid.of("34600000002@s.whatsapp.net"), NOW);
    when(conversations.findById(foreign.id())).thenReturn(Optional.of(foreign));

    String result = apply("leave_supervisor_note", "c_2", null);

    assertThat(result).contains("unknown");
    nothingHappened(result);
  }

  @Test
  void ownerThreadsAndWebsiteChatsAreOutOfReach() {
    nothingHappened(apply("pause_conversation", requireKnown(ownerThread), null));
    Conversation web = Conversation.startWeb(ConversationId.of("c_web"), bot.id(),
        WhatsappJid.of("s1@web"), NOW);
    nothingHappened(apply("flag_conversation", requireKnown(web), null));
  }

  private String requireKnown(Conversation c) {
    when(conversations.findById(c.id())).thenReturn(Optional.of(c));
    return c.id().value();
  }

  @Test
  void aWakeActsOnlyOnTheConversationsItsEventsNamed() {
    nothingHappened(apply("pause_conversation", "c_1", Set.of(ConversationId.of("c_other"))));
    assertThat(customer.isBotPaused()).isFalse();
  }

  @Test
  void aMutedContactStaysPaused() {
    customer.pauseForContact(NOW);

    String result = apply("resume_conversation", "c_1", null);

    assertThat(result).contains("contact list");
    nothingHappened(result);
    assertThat(customer.isBotPaused()).isTrue();
  }

  @Test
  void theOwnersOwnPauseIsNotLiftedOrRestamped() {
    Instant ownerPausedAt = NOW.minusSeconds(60);
    customer.pauseBot(ownerPausedAt);

    nothingHappened(apply("resume_conversation", "c_1", null));
    nothingHappened(apply("pause_conversation", "c_1", null));

    assertThat(customer.botPausedAt()).contains(ownerPausedAt);
  }
}
