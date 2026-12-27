package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway.ReplyButton;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OwnerProposalButtonsTest {
  private static final Instant T = Instant.parse("2026-12-27T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");

  private final OwnerThreadMessenger messenger = mock(OwnerThreadMessenger.class);
  private final Clock clock = mock(Clock.class);
  private final OwnerProposalButtons buttons = new OwnerProposalButtons(messenger,
      new ProposalDecisions(mock(AssistantProposalRepository.class),
          mock(OwnerActionLogRepository.class), mock(IdGenerator.class)),
      mock(ProcessedMessageStore.class), clock);
  private final Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Helper", "Friendly", T);
  private final Conversation thread = Conversation.start(ConversationId.of("c-owner"), BOT_ID,
      WhatsappJid.of("5511999999999@s.whatsapp.net"), T);
  private Instant now = T;

  @BeforeEach
  void setUp() {
    when(clock.now()).thenAnswer(inv -> now);
    when(messenger.send(any(Bot.class), any(Conversation.class), anyString())).thenReturn("wamid.text");
    when(messenger.sendButtons(any(Bot.class), any(Conversation.class), anyString(), anyList()))
        .thenReturn("wamid.buttons");
  }

  private AssistantProposal proposal(String id, String summary) {
    return AssistantProposal.pending(id, BOT_ID, thread.id(), AssistantProposal.Kind.SEND_EMAIL,
        Map.of(), summary, T);
  }

  @Test
  void valencianAndDefaultLabelsKeepTheSameActionIds() {
    assertThat(OwnerProposalButtons.buttons("va", "p")).containsExactly(
        new ReplyButton("OWNER_APPROVE:p", "Aprovar"), new ReplyButton("OWNER_DECLINE:p", "Rebutjar"));
    assertThat(OwnerProposalButtons.buttons(null, "p")).containsExactly(
        new ReplyButton("OWNER_APPROVE:p", "Aprobar"), new ReplyButton("OWNER_DECLINE:p", "Rechazar"));
  }

  @Test
  void readingTimeIsFiveSecondsForEachWhatsappMessageTheProposalWasSplitInto() {
    AssistantProposal one = proposal("one", "short");
    // Two 4096-character texts plus the buttons message.
    AssistantProposal three = proposal("three", "x".repeat(5_000));
    buttons.show(bot, thread, List.of(one, three));

    now = T.plusSeconds(4);
    assertThat(buttons.wasShown(one, thread, now)).isFalse();
    now = T.plusSeconds(5);
    assertThat(buttons.wasShown(one, thread, now)).isTrue();
    assertThat(buttons.wasShown(three, thread, now)).isFalse();
    now = T.plusSeconds(14);
    assertThat(buttons.wasShown(three, thread, now)).isFalse();
    now = T.plusSeconds(15);
    assertThat(buttons.wasShown(three, thread, now)).isTrue();
  }

  @Test
  void anAssistantMessageAfterTheProposalWasShownMakesAYesAboutSomethingElse() {
    AssistantProposal proposal = proposal("p", "summary");
    thread.appendAssistantMessage(MessageId.of("reply"), "Here it is", T);
    buttons.show(bot, thread, List.of(proposal));
    now = T.plusSeconds(10);
    thread.appendUserMessage(MessageId.of("owner"), "hmm", T.plusSeconds(2));
    assertThat(buttons.wasShown(proposal, thread, now)).isTrue();

    // Stamped before the proposal was shown, as the reply to an earlier message is.
    thread.appendAssistantMessage(MessageId.of("question"), "Which day?", T);

    assertThat(buttons.wasShown(proposal, thread, now)).isFalse();
  }

  @Test
  void showingAgainRestartsTheReadingTimeAndItsOwnMessageIsNotALaterOne() {
    AssistantProposal proposal = proposal("p", "summary");
    buttons.show(bot, thread, List.of(proposal));
    now = T.plusSeconds(10);
    thread.appendAssistantMessage(MessageId.of("question"), "Which day?", now);
    assertThat(buttons.wasShown(proposal, thread, now)).isFalse();

    thread.appendAssistantMessage(MessageId.of("again"), "summary", now);
    buttons.show(bot, thread, List.of(proposal));
    assertThat(buttons.wasShown(proposal, thread, now)).isFalse();

    now = T.plusSeconds(15);
    assertThat(buttons.wasShown(proposal, thread, now)).isTrue();
  }
}
