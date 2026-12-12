package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DismissSupervisionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private final ConversationRepository conversations = mock(ConversationRepository.class);
  private final BotRepository bots = mock(BotRepository.class);
  private final Conversation conversation = Conversation.start(ConversationId.of("c_1"),
      BotId.of("b_1"), WhatsappJid.of("34600000001@s.whatsapp.net"), NOW);
  private final DismissSupervisionService service =
      new DismissSupervisionService(conversations, bots);

  @BeforeEach
  void setUp() {
    conversation.leaveSupervisorNote("n", NOW);
    conversation.flag("why", NOW);
    when(conversations.findById(conversation.id())).thenReturn(Optional.of(conversation));
    when(conversations.save(conversation)).thenReturn(conversation);
    when(bots.findById(BotId.of("b_1")))
        .thenReturn(Optional.of(Bot.create(BotId.of("b_1"), UserId.of("u_1"), "S", "p", NOW)));
  }

  @Test
  void theOwnerClearsTheNoteAndTheFlag() {
    service.clearNote(UserId.of("u_1"), conversation.id());
    assertThat(conversation.supervisorNote()).isEmpty();
    assertThat(conversation.supervisorNoteChanged()).isTrue();
    assertThat(conversation.flagReason()).contains("why");

    service.clearFlag(UserId.of("u_1"), conversation.id());
    assertThat(conversation.flagReason()).isEmpty();
  }

  @Test
  void someoneElsesConversationReadsAsMissing() {
    assertThatThrownBy(() -> service.clearFlag(UserId.of("u_2"), conversation.id()))
        .isInstanceOf(ConversationNotFoundException.class);
    verify(conversations, never()).save(any());
  }
}
