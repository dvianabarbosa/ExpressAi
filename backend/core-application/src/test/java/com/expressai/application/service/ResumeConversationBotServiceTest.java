package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ResumeConversationBotUseCase;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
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
class ResumeConversationBotServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private Clock clock;
  @Mock private BotContactRepository contacts;

  private ResumeConversationBotUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ResumeConversationBotService(conversations, bots, clock, contacts);
  }

  @Test
  void resumeClearsPauseFlag() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.pauseBot(NOW.plusSeconds(30));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation result = useCase.resume(
        new ResumeConversationBotUseCase.Command(OWNER, CONV_ID));

    assertThat(result.isBotPaused()).isFalse();
    assertThat(result.botPausedAt()).isEmpty();
  }

  @Test
  void resumeRefusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.resume(
            new ResumeConversationBotUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }

  /** Spec 2026-09-05 v2 §2: an unlinked owner thread is now visible in the list, and its pause
   *  must be resumable there. The check is by bot owner, never by kind. */
  @Test
  void resumeWorksOnAnOwnerAdminThreadForTheBotsOwner() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.markOwnerAdmin();
    conv.pauseBot(NOW.plusSeconds(30));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation result = useCase.resume(
        new ResumeConversationBotUseCase.Command(OWNER, CONV_ID));

    assertThat(result.isBotPaused()).isFalse();
    assertThat(result.isOwnerAdmin()).isTrue();
  }

  @Test
  void resumeOnAnOwnerAdminThreadStillRefusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.markOwnerAdmin();
    conv.pauseBot(NOW.plusSeconds(30));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.resume(
            new ResumeConversationBotUseCase.Command(OWNER, CONV_ID)))
        .isInstanceOf(BotOwnershipException.class);
    assertThat(conv.isBotPaused()).isTrue();
  }

  /** Spec 2026-09-09 §3: the list is the only source of truth — resuming a thread paused by a
   *  muted contact unmutes the contact, or the next message would silence it again. */
  @Test
  void resumeOnAContactPausedThreadUnmutesTheContact() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.pauseForContact(NOW.plusSeconds(30));
    E164Phone phone = E164Phone.of("+5511999999999");
    BotContact muted = BotContact.create(BOT_ID, phone, "Mamá", BotContact.Source.PHONE, true, NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(contacts.find(BOT_ID, phone)).thenReturn(Optional.of(muted));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Conversation result = useCase.resume(new ResumeConversationBotUseCase.Command(OWNER, CONV_ID));

    assertThat(result.isBotPaused()).isFalse();
    assertThat(result.isPausedByContact()).isFalse();
    ArgumentCaptor<BotContact> saved = ArgumentCaptor.forClass(BotContact.class);
    verify(contacts).save(saved.capture());
    assertThat(saved.getValue().muted()).isFalse();
    assertThat(saved.getValue().name()).isEqualTo("Mamá");
  }

  @Test
  void resumeOnAManuallyPausedThreadTouchesNoContact() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation conv = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    conv.pauseBot(NOW.plusSeconds(30));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conv));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW.plusSeconds(60));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.resume(new ResumeConversationBotUseCase.Command(OWNER, CONV_ID));

    verifyNoInteractions(contacts);
  }
}
