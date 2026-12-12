package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendConversationReplyUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.exception.BotNotFoundException;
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
class SendConversationReplyServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private WhatsappGateway whatsapp;
  @Mock private InstagramGateway instagram;
  @Mock private com.expressai.application.port.in.WebChatRelayUseCase webChat;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private SendConversationReplyUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new SendConversationReplyService(
        bots, conversations, processedMessages, whatsapp, instagram, webChat, ids, clock);
  }

  /** A website visitor's thread: the reply goes to their widget through the web chat relay, and
   *  WhatsApp is never called (the web jid has no phone number). */
  @Test
  void aReplyOnAWebThreadGoesToTheVisitorsWidget() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID", "+15551234567", NOW);
    Conversation conversation = Conversation.startWeb(
        CONV_ID, BOT_ID, WhatsappJid.ofWeb("0b6f3c1e-2a4d-4c6b-9e1f-7a8b9c0d1e2f"), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("m-1");

    useCase.send(new SendConversationReplyUseCase.Command(OWNER, CONV_ID, "Hola, ¿en qué te ayudo?"));

    org.mockito.Mockito.verify(webChat).deliverToVisitor(conversation, "Hola, ¿en qué te ayudo?", NOW);
    org.mockito.Mockito.verifyNoInteractions(whatsapp, instagram);
    org.assertj.core.api.Assertions.assertThat(conversation.messages())
        .extracting(m -> m.content()).containsExactly("Hola, ¿en qué te ayudo?");
  }

  @Test
  void theAssistantThreadIsNeverSentTo() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    Conversation thread = Conversation.startDashboard(
        CONV_ID, BOT_ID, WhatsappJid.ofDashboard(BOT_ID.value()), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> useCase.send(
            new SendConversationReplyUseCase.Command(OWNER, CONV_ID, "hi")))
        .isInstanceOf(IllegalArgumentException.class);
    org.mockito.Mockito.verifyNoInteractions(whatsapp, instagram, webChat);
  }

  @Test
  void sendPersistsManualReplyAndSendsText() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID", "+15551234567", NOW);
    Conversation conversation = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);

    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("m_1");
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq("PNID"), eq(conversation.jid()), eq("Manual reply")))
        .thenReturn("wamid.manual-1");

    Message reply = useCase.send(new SendConversationReplyUseCase.Command(
        OWNER, CONV_ID, "Manual reply"));

    assertThat(reply.manualReply()).isTrue();
    assertThat(reply.content()).isEqualTo("Manual reply");

    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCap.capture());
    assertThat(convCap.getValue().messages())
        .extracting(Message::manualReply)
        .containsExactly(true);
    assertThat(convCap.getValue().isBotPaused()).isTrue();
    verify(processedMessages).recordIfAbsent("wamid.manual-1");
  }

  @Test
  void sendRoutesInstagramThreadThroughInstagramGateway() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.setCapabilities(java.util.List.of(Bot.CAPABILITY_INSTAGRAM), NOW);
    bot.connectInstagram("17841400000000000", "ana", "IG_TOKEN", NOW.plusSeconds(3600), NOW);
    Conversation conversation = Conversation.startInstagram(
        CONV_ID, BOT_ID, WhatsappJid.ofInstagram("9876543210"), NOW);

    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("m_1");
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(instagram.sendText("IG_TOKEN", "9876543210", "Manual reply")).thenReturn("mid.manual-1");

    Message reply = useCase.send(new SendConversationReplyUseCase.Command(
        OWNER, CONV_ID, "Manual reply"));

    assertThat(reply.manualReply()).isTrue();
    verify(instagram).sendText("IG_TOKEN", "9876543210", "Manual reply");
    verifyNoInteractions(whatsapp);
    verify(processedMessages).recordIfAbsent("mid.manual-1");
  }

  @Test
  void sendThrowsWhenConversationMissing() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.send(new SendConversationReplyUseCase.Command(
            OWNER, CONV_ID, "Manual reply")))
        .isInstanceOf(ConversationNotFoundException.class);
  }

  @Test
  void sendThrowsWhenBotMissing() {
    Conversation conversation = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.send(new SendConversationReplyUseCase.Command(
            OWNER, CONV_ID, "Manual reply")))
        .isInstanceOf(BotNotFoundException.class);
  }
}
