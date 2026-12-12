package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ResetConversationContextUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResetConversationContextServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-24T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");
  private static final WhatsappJid JID = WhatsappJid.of("34612345678@s.whatsapp.net");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private ResetConversationContextUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ResetConversationContextService(conversations, bots, clock);
  }

  @Test
  void resetCheckpointsTheContextAndSaves() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(CONV_ID, BOT_ID, JID, NOW);
    conv.appendUserMessage(MessageId.of("m1"), "cuanto cuesta?", NOW.plusSeconds(1));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.reset(new ResetConversationContextUseCase.Command(OWNER, CONV_ID));

    ArgumentCaptor<Conversation> cap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(cap.capture());
    assertThat(cap.getValue().contextCheckpointAt()).contains(NOW.plusSeconds(60));
    // The bubbles stay: only the model's view of them is cleared.
    assertThat(cap.getValue().recentMessages(20)).hasSize(1);
    assertThat(cap.getValue().recentMessagesForAiContext(20)).isEmpty();
  }

  @Test
  void resetDoesNotRecordAPurchase() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(CONV_ID, BOT_ID, JID, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.reset(new ResetConversationContextUseCase.Command(OWNER, CONV_ID));

    ArgumentCaptor<Conversation> cap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(cap.capture());
    assertThat(cap.getValue().completedOrderCount()).isZero();
    assertThat(cap.getValue().isFirstTimeBuyer()).isTrue();
  }

  @Test
  void resetRefusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    Conversation conv = Conversation.start(CONV_ID, BOT_ID, JID, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.reset(
            new ResetConversationContextUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(BotOwnershipException.class);
    verify(conversations, never()).save(any());
  }

  @Test
  void resetThrowsWhenConversationMissing() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.reset(
            new ResetConversationContextUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(ConversationNotFoundException.class);
  }
}
