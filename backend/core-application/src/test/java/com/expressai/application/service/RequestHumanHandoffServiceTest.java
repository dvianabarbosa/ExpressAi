package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RequestHumanHandoffUseCase;
import com.expressai.application.port.in.RequestHumanHandoffUseCase.Command;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RequestHumanHandoffServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-06T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("conv-1");

  @Mock private ConversationRepository conversations;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private Conversation conversation;
  private RequestHumanHandoffUseCase service;

  @BeforeEach
  void setUp() {
    conversation = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW.minusSeconds(3600));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    service = new RequestHumanHandoffService(conversations, ids, clock);
  }

  /** Stubs only the happy-path tests need — the validation-failure tests below throw before ever
   *  reaching {@code clock.now()}/{@code ids.newId()}/{@code conversations.save}, and Mockito's
   *  strict stubbing (rightly) fails a test that stubs a call it never makes. */
  private void stubSuccessfulSave() {
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(clock.now()).thenReturn(NOW);
    // Unique per call so two handoffs in the same test don't collide on message id.
    AtomicInteger seq = new AtomicInteger();
    when(ids.newId()).thenAnswer(inv -> "msg-" + seq.incrementAndGet());
  }

  private Command command(String reason) {
    return new Command("conv-1", reason, "WHATSAPP");
  }

  @Test
  void handoff_pauses_the_bot_so_the_owner_owns_the_thread() {
    stubSuccessfulSave();
    service.request(command("Quiere hablar con una persona"));

    assertThat(conversation.isBotPaused()).isTrue();
  }

  @Test
  void handoff_records_the_reason_in_the_thread() {
    stubSuccessfulSave();
    service.request(command("Quiere hablar con una persona"));

    Message last = conversation.messages().get(conversation.messages().size() - 1);
    assertThat(last.content()).contains("Quiere hablar con una persona");
  }

  @Test
  void a_second_handoff_refreshes_the_pause_without_duplicating_it() {
    stubSuccessfulSave();
    service.request(command("primera"));
    service.request(command("segunda"));

    assertThat(conversation.isBotPaused()).isTrue();
  }

  @Test
  void rejectsBlankReason() {
    assertThatThrownBy(() -> service.request(new Command("conv-1", "  ", "WHATSAPP")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsUnknownConversation() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.request(command("Quiere hablar con una persona")))
        .isInstanceOf(ConversationNotFoundException.class);
  }
}
