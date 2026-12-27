package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.exception.MessagingWindowClosedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendApiMessageServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-18T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId CONV = ConversationId.of("c1");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private WhatsappGateway whatsapp;
  @Mock private InstagramGateway instagram;
  @Mock private Clock clock;

  private SendApiMessageService service;

  @BeforeEach
  void setUp() {
    AtomicInteger seq = new AtomicInteger();
    service = new SendApiMessageService(
        bots, conversations, processedMessages, whatsapp, instagram,
        () -> "id-" + seq.incrementAndGet(), clock);
  }

  private Bot connectedBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999", NOW.minusSeconds(86400));
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW.minusSeconds(86400));
    return bot;
  }

  private Conversation conversationWithInboundAt(Instant inboundAt) {
    Conversation conversation = Conversation.start(
        CONV, BOT_ID, WhatsappJid.of("34600000001@s.whatsapp.net"), inboundAt);
    conversation.appendUserMessage(MessageId.of("in-1"), "hola", inboundAt);
    return conversation;
  }

  @Test
  void sendsInsideWindowAndReturnsWireMessage() {
    Conversation conversation = conversationWithInboundAt(NOW.minusSeconds(3600));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(conversations.findById(CONV)).thenReturn(Optional.of(conversation));
    when(clock.now()).thenReturn(NOW);
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(anyString(), any(WhatsappJid.class), anyString())).thenReturn("wamid-1");

    var message = service.send(BOT_ID, CONV, "your order is ready");

    assertThat(message.get("customer_id")).isEqualTo(CONV.value());
    assertThat(message.get("text")).isEqualTo("your order is ready");
    assertThat(message.get("created_at")).isEqualTo(NOW.toString());
    // An API send is automation alongside the bot, NOT a human takeover — regression guard for
    // the launch bug where appendManualAssistantMessage silently paused the bot.
    assertThat(conversation.isBotPaused()).isFalse();
  }

  @Test
  void refusesOutsideThe24hWindow() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(conversations.findById(CONV))
        .thenReturn(Optional.of(conversationWithInboundAt(NOW.minus(Duration.ofHours(25)))));
    when(clock.now()).thenReturn(NOW);

    assertThatThrownBy(() -> service.send(BOT_ID, CONV, "hi"))
        .isInstanceOf(MessagingWindowClosedException.class);
  }

  @Test
  void refusesConversationBelongingToAnotherBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    Conversation foreign = Conversation.start(
        CONV, BotId.of("bot-other"), WhatsappJid.of("34600000001@s.whatsapp.net"), NOW);
    when(conversations.findById(CONV)).thenReturn(Optional.of(foreign));

    assertThatThrownBy(() -> service.send(BOT_ID, CONV, "hi"))
        .isInstanceOf(ConversationNotFoundException.class);
  }

  @Test void hiddenManagerThreadIsNotAnApiRecipient() {
    Conversation thread = Conversation.startManager(CONV, BOT_ID, WhatsappJid.ofManager("34555"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    when(conversations.findById(CONV)).thenReturn(Optional.of(thread));
    assertThatThrownBy(() -> service.send(BOT_ID, CONV, "test"))
        .isInstanceOf(ConversationNotFoundException.class);
    org.mockito.Mockito.verifyNoInteractions(whatsapp, instagram);
  }
}
