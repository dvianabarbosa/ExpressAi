package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.HideConversationUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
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
class HideConversationServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private HideConversationUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new HideConversationService(conversations, bots, clock);
  }

  @Test
  void hideMarksConversationHiddenAndSaves() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.hide(new HideConversationUseCase.Command(OWNER, CONV_ID));

    ArgumentCaptor<Conversation> cap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(cap.capture());
    assertThat(cap.getValue().isHidden()).isTrue();
    assertThat(cap.getValue().hiddenAt()).contains(NOW.plusSeconds(60));
  }

  @Test
  void hideRefusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.hide(
            new HideConversationUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(BotOwnershipException.class);
    verify(conversations, never()).save(any());
  }

  @Test
  void hideThrowsWhenConversationMissing() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.hide(
            new HideConversationUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(ConversationNotFoundException.class);
  }
}
