package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.IngestOwnerEchoUseCase.Command;
import com.expressai.application.port.in.IngestOwnerEchoUseCase.Result;
import com.expressai.application.port.out.BotContactRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.BotContact;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.E164Phone;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IngestOwnerEchoServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-25T10:00:00Z");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;
  @Mock private BotContactRepository contacts;

  private IngestOwnerEchoService service;

  @BeforeEach
  void setUp() {
    service = new IngestOwnerEchoService(
        bots, conversations, processedMessages, ids, clock, (b, t, d) -> {}, contacts);
  }

  private static Bot connectedBot() {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("user-1"), "n", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", null, NOW);
    return bot;
  }

  /** A bot that knows its own number, so the self-chat control channel is available. The stored
   *  form deliberately carries "+" and spaces the way Meta's display_phone_number does — an echo's
   *  `to` arrives as bare digits, so the comparison has to normalise both sides. */
  private static Bot botWithOwnNumber() {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("user-1"), "n", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34 600 000 093", NOW);
    return bot;
  }

  @Test
  void recordsOwnerMessageFromTheAppEcho() {
    when(processedMessages.recordIfAbsent("echo-1")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-1");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-1", "34600111222", "Voy en 5 min"));

    assertThat(result).isEqualTo(Result.RECORDED);
    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    Conversation saved = captor.getValue();
    assertThat(saved.messages()).hasSize(1);
    assertThat(saved.messages().get(0).role()).isEqualTo(MessageRole.OWNER);
    assertThat(saved.messages().get(0).content()).isEqualTo("Voy en 5 min");
  }

  @Test
  void ownerEchoPausesTheBotLikeAPanelReply() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-1")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-1");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-1", "34600111222", "Voy en 5 min"));

    assertThat(result).isEqualTo(Result.RECORDED);
    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    assertThat(captor.getValue().isBotPaused()).isTrue();
    assertThat(captor.getValue().botPausedAt()).contains(NOW);
  }

  /** Cold outreach: the owner writes first to a contact we have never seen. The thread is born
   *  here, so there is no bot activity to take over — and the owner has never seen the bot answer
   *  in it, so would have no reason to think of "/bot". It starts unpaused. */
  @Test
  void ownerEchoToABrandNewContactRecordsTheMessageButDoesNotPause() {
    when(processedMessages.recordIfAbsent("echo-10")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-10");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-10", "34600999888", "Hola, te escribo de la tienda"));

    assertThat(result).isEqualTo(Result.RECORDED);
    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    Conversation saved = captor.getValue();
    assertThat(saved.messages()).hasSize(1);
    assertThat(saved.messages().get(0).role()).isEqualTo(MessageRole.OWNER);
    assertThat(saved.isBotPaused()).isFalse();
  }

  @Test
  void ownerEchoOnAnAlreadyPausedConversationStaysPaused() {
    Instant earlier = NOW.minusSeconds(600);
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), earlier);
    existing.pauseBot(earlier);

    when(processedMessages.recordIfAbsent("echo-2")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-2");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-2", "34600111222", "sigo aqui"));

    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    assertThat(captor.getValue().isBotPaused()).isTrue();
    assertThat(captor.getValue().botPausedAt()).contains(NOW);
  }

  @Test
  void ignoresDuplicateEchoByWamid() {
    when(processedMessages.recordIfAbsent("echo-1")).thenReturn(false);

    Result result = service.ingest(new Command("PNID_1", null, "echo-1", "34600111222", "hi"));

    assertThat(result).isEqualTo(Result.IGNORED_DUPLICATE);
    verify(bots, never()).findByWhatsappPhoneNumberId(any());
    verify(conversations, never()).save(any());
  }

  @Test
  void ignoresWhenNoBotForNumber() {
    when(processedMessages.recordIfAbsent("echo-1")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_X")).thenReturn(Optional.empty());

    Result result = service.ingest(new Command("PNID_X", null, "echo-1", "34600111222", "hi"));

    assertThat(result).isEqualTo(Result.IGNORED_NO_BOT);
    verify(conversations, never()).save(any());
  }

  @Test
  void echoOfOurOwnRecentSendDoesNotPause() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    existing.appendUserMessage(MessageId.of("m-0"), "hola", NOW.minusSeconds(90));
    existing.appendAssistantMessage(MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(30));

    when(processedMessages.recordIfAbsent("echo-7")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-7");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-7", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isFalse();
  }

  @Test
  void echoMatchingAnOldAssistantMessagePausesNormally() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(6000));
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(3600));

    when(processedMessages.recordIfAbsent("echo-8")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-8");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-8", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isTrue();
  }

  @Test
  void echoDifferingFromOurLastSendPausesNormally() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(30));

    when(processedMessages.recordIfAbsent("echo-9")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-9");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-9", "34600111222", "Perdona, salgo ya"));

    assertThat(existing.isBotPaused()).isTrue();
  }

  /** A newer assistant turn must not shadow the real match: the bot replies, a payment
   *  confirmation lands seconds later, then the echo of the FIRST send arrives (in-memory wamid
   *  dedupe emptied by a restart). Comparing only the newest assistant message would see a
   *  mismatch and switch the bot off with no human involved. */
  @Test
  void echoMatchingAnEarlierSendInTheWindowDoesNotPause() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(40));
    existing.appendAssistantMessage(MessageId.of("m-2"), "Pago recibido", NOW.minusSeconds(30));

    when(processedMessages.recordIfAbsent("echo-11")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-11");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-11", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isFalse();
  }

  /** No message older than the window may abort the scan, from EITHER end. messages() is not
   *  ordered by createdAt: RunPendingAiTurnService stamps a merged burst reply at the burst's
   *  consumedThrough rather than at send time, so an assistant message can sit at the TAIL with a
   *  timestamp older than the one before it — and every thread has old messages at its HEAD. An
   *  age-based early exit in either direction returns false here, and false means pause: the bot
   *  would be switched off even though the echo plainly matches a send inside the window.
   *
   *  <p>Sandwiches the real, in-window match between two out-of-window assistant messages so the
   *  test fails whichever direction a future early exit is added in. */
  @Test
  void anOutOfWindowMessageAtEitherEndDoesNotAbortTheScan() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(6000));
    // Ordinary old history at the head.
    existing.appendAssistantMessage(MessageId.of("m-0"), "Buenos dias", NOW.minusSeconds(3600));
    // The real send, well inside the window.
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(30));
    // A merged burst reply appended afterwards but stamped in the past, hence out of the window.
    existing.appendAssistantMessage(MessageId.of("m-2"), "Gracias", NOW.minusSeconds(3600));

    when(processedMessages.recordIfAbsent("echo-14")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-14");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-14", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isFalse();
  }

  /** SELF_ECHO_WINDOW (2 minutes) is inclusive at its far edge. */
  @Test
  void assistantMessageExactlyAtTheWindowEdgeStillCountsAsOurOwnSend() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(120));

    when(processedMessages.recordIfAbsent("echo-12")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-12");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-12", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isFalse();
  }

  /** One second past the edge is outside the window: treated as the owner typing. */
  @Test
  void assistantMessageOneSecondPastTheWindowEdgePauses() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    existing.appendAssistantMessage(
        MessageId.of("m-1"), "Tu pedido va en camino", NOW.minusSeconds(121));

    when(processedMessages.recordIfAbsent("echo-13")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-13");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    service.ingest(new Command("PNID_1", null, "echo-13", "34600111222", "Tu pedido va en camino"));

    assertThat(existing.isBotPaused()).isTrue();
  }

  @Test
  void aSelfChatEchoIsNeverStored() {
    // The bot's stored number is "+34 600 000 093" and the echo's `to` is "34600000093", so this
    // also pins the digits-only normalisation — without it the two would not compare equal.
    // clock.now() is deliberately NOT stubbed: the self-chat branch returns before the service
    // reads the clock, and Mockito's strict stubs fail the test on an unused stub.
    when(processedMessages.recordIfAbsent("echo-self-1")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-self-1", "34600000093", "nota para mi"));

    assertThat(result).isEqualTo(Result.IGNORED_SELF_CHAT);
    verify(conversations, never()).save(any());
    verify(conversations, never()).findByBotIdAndJid(any(), any());
  }

  @Test
  void anEchoToACustomerIsStillStoredWhenTheBotKnowsItsOwnNumber() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-cust")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(ids.newId()).thenReturn("msg-c");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-cust", "34600111222", "voy en 5 min"));

    assertThat(result).isEqualTo(Result.RECORDED);
    assertThat(existing.messages()).hasSize(1);
    assertThat(existing.isBotPaused()).isTrue();
  }

  /** A freshly onboarded coexistence bot has a null whatsappNumber —
   *  OnboardCoexistenceNumberService attaches the phone-number-id with no number, and the number is otherwise only learned from an
   *  INBOUND customer message. So an owner who finishes signup and opens their self-chat before any
   *  customer has ever written in used to fall straight through to the store path, creating a
   *  phantom contact keyed to their own number that nothing ever deletes. The echo's own metadata
   *  carries display_phone_number, so the number is learned here, on the very first echo. */
  @Test
  void anEchoTeachesANewlyOnboardedBotItsOwnNumberSoTheSelfChatIsNeverStored() {
    Bot freshlyOnboarded = connectedBot();
    assertThat(freshlyOnboarded.whatsappNumber()).isEmpty();

    when(processedMessages.recordIfAbsent("echo-first")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(freshlyOnboarded));
    when(clock.now()).thenReturn(NOW);

    Result result = service.ingest(new Command(
        "PNID_1", "+34 600 000 093", "echo-first", "34600000093", "nota para mi"));

    assertThat(result).isEqualTo(Result.IGNORED_SELF_CHAT);
    assertThat(freshlyOnboarded.whatsappNumber()).contains("+34 600 000 093");
    verify(bots).save(freshlyOnboarded);
    verify(conversations, never()).save(any());
    verify(conversations, never()).findByBotIdAndJid(any(), any());
  }

  /** ...and the control channel works on that same first echo, not just the storing suppression. */
  @Test
  void slashBotWorksOnTheFirstEchoOfANewlyOnboardedBot() {
    Conversation paused = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    paused.pauseBot(NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-first-cmd")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(any(BotId.class))).thenReturn(List.of(paused));

    Result result = service.ingest(
        new Command("PNID_1", "+34 600 000 093", "echo-first-cmd", "34600000093", "/bot"));

    assertThat(result).isEqualTo(Result.RESUMED);
    assertThat(paused.isBotPaused()).isFalse();
  }

  /** Auto-learning must never overwrite a number we already know, and must not save the bot when
   *  there is nothing new to record — Meta's metadata is the same value every time. */
  @Test
  void aKnownOwnNumberIsNeitherOverwrittenNorReSaved() {
    Bot bot = botWithOwnNumber();

    when(processedMessages.recordIfAbsent("echo-known")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(any(BotId.class))).thenReturn(List.of());

    Result result = service.ingest(
        new Command("PNID_1", "+34 999 000 111", "echo-known", "34600000093", "/bot"));

    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    assertThat(bot.whatsappNumber()).contains("+34 600 000 093");
    verify(bots, never()).save(any());
  }

  @Test
  void aBotWithNoOwnNumberHasNoControlChannel() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600000093@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-nonum")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-n");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-nonum", "34600000093", "hola"));

    assertThat(result).isEqualTo(Result.RECORDED);
    assertThat(existing.messages()).hasSize(1);
  }

  /** The missing-own-number condition is a standing misconfiguration, not a per-message event: two
   *  echoes from the same under-configured bot must log the warning once, not twice. */
  @Test
  void missingOwnNumberWarningIsLoggedAtMostOncePerBot() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600000093@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-w1")).thenReturn(true);
    when(processedMessages.recordIfAbsent("echo-w2")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(ids.newId()).thenReturn("msg-w1", "msg-w2");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    // The service logs via System.getLogger(getClass().getName()), which (absent an SLF4J
    // System.LoggerFinder bridge on the test classpath) is backed by the java.util.logging
    // logger of the same name — attach a handler there to capture the records.
    java.util.logging.Logger julLogger =
        java.util.logging.Logger.getLogger(IngestOwnerEchoService.class.getName());
    java.util.List<java.util.logging.LogRecord> captured = new java.util.ArrayList<>();
    java.util.logging.Handler handler = new java.util.logging.Handler() {
      @Override public void publish(java.util.logging.LogRecord record) { captured.add(record); }
      @Override public void flush() {}
      @Override public void close() {}
    };
    handler.setLevel(java.util.logging.Level.ALL);
    // JUL loggers are global and live for the whole JVM, so the level has to go back exactly as it
    // was (null included — that means "inherit from the parent") or every later test in this JVM
    // runs with this logger forced to ALL.
    java.util.logging.Level originalLevel = julLogger.getLevel();
    julLogger.setLevel(java.util.logging.Level.ALL);
    julLogger.addHandler(handler);
    try {
      service.ingest(new Command("PNID_1", null, "echo-w1", "34600000093", "hola"));
      service.ingest(new Command("PNID_1", null, "echo-w2", "34600000093", "sigo aqui"));
    } finally {
      julLogger.removeHandler(handler);
      julLogger.setLevel(originalLevel);
    }

    assertThat(captured).hasSize(1);
    assertThat(captured.get(0).getLevel()).isEqualTo(java.util.logging.Level.WARNING);
    assertThat(captured.get(0).getMessage()).contains("bot-1").contains("whatsappNumber");
  }

  @Test
  void bareSlashBotResumesEveryPausedThread() {
    Conversation one = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    one.pauseBot(NOW.minusSeconds(600));
    Conversation two = Conversation.start(
        ConversationId.of("c-2"), BotId.of("bot-1"),
        WhatsappJid.of("34600333444@s.whatsapp.net"), NOW.minusSeconds(600));
    two.pauseBot(NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-all")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(any(BotId.class))).thenReturn(List.of(one, two));

    Result result = service.ingest(new Command("PNID_1", null, "echo-all", "34600000093", "/bot"));

    assertThat(result).isEqualTo(Result.RESUMED);
    assertThat(one.isBotPaused()).isFalse();
    assertThat(two.isBotPaused()).isFalse();
    verify(conversations, times(2)).save(any(Conversation.class));
  }

  @Test
  void bareSlashBotWithNothingPausedResumesNothing() {
    when(processedMessages.recordIfAbsent("echo-none")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(any(BotId.class))).thenReturn(List.of());

    Result result = service.ingest(new Command("PNID_1", null, "echo-none", "34600000093", "/bot"));

    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    verify(conversations, never()).save(any());
  }

  @Test
  void slashBotWithANumberResumesOnlyThatThread() {
    Conversation target = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    target.pauseBot(NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-one")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(target));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-one", "34600000093", "/bot 34600111222"));

    assertThat(result).isEqualTo(Result.RESUMED);
    assertThat(target.isBotPaused()).isFalse();
    verify(conversations, never()).findPausedByBotId(any());
  }

  @Test
  void slashBotWithAnUnknownNumberResumesNothing() {
    when(processedMessages.recordIfAbsent("echo-unknown")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-unknown", "34600000093", "/bot 34699999999"));

    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    verify(conversations, never()).save(any());
  }

  @Test
  void slashResetWithANumberClearsThatThreadsAiContext() {
    Conversation target = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));
    target.appendUserMessage(MessageId.of("m1"), "cuanto cuesta?", NOW.minusSeconds(300));

    when(processedMessages.recordIfAbsent("echo-reset")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(target));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-reset", "34600000093", "/reset 34600111222"));

    assertThat(result).isEqualTo(Result.CONTEXT_RESET);
    assertThat(target.contextCheckpointAt()).contains(NOW);
    assertThat(target.recentMessagesForAiContext(20)).isEmpty();
    // The bubble itself survives — only the model stops seeing it.
    assertThat(target.recentMessages(20)).hasSize(1);
    verify(conversations).save(target);
  }

  /** The phantom-contact guard: an unknown number must resolve to nothing, never to a freshly
   *  created thread. */
  @Test
  void slashResetWithAnUnknownNumberCreatesNothing() {
    when(processedMessages.recordIfAbsent("echo-reset-unknown")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-reset-unknown", "34600000093", "/reset 34699999999"));

    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    verify(conversations, never()).save(any());
  }

  /** Bare "/reset" has no target and the self-chat cannot be replied to, so there is no usage hint
   *  to send. It must do nothing at all rather than guess a thread. */
  @Test
  void bareSlashResetDoesNothing() {
    when(processedMessages.recordIfAbsent("echo-reset-bare")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-reset-bare", "34600000093", "/reset"));

    assertThat(result).isEqualTo(Result.IGNORED_SELF_CHAT);
    verify(conversations, never()).findByBotIdAndJid(any(), any());
    verify(conversations, never()).save(any());
  }

  /** Same word-boundary guard as "/bot", pinned by a payload that discriminates: weaken the check
   *  to a bare startsWith("/reset") and the argument becomes a valid number. */
  @Test
  void aWordMerelyStartingWithSlashResetIsNotTheCommand() {
    when(processedMessages.recordIfAbsent("echo-resetter")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-resetter", "34600000093", "/reset34600111222"));

    assertThat(result).isEqualTo(Result.IGNORED_SELF_CHAT);
    verify(conversations, never()).findByBotIdAndJid(any(), any());
    verify(conversations, never()).save(any());
  }

  @Test
  void slashResetToleratesWhitespaceAndCase() {
    Conversation target = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-reset-case")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(target));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-reset-case", "34600000093", "  /RESET  +34 600 111 222 "));

    assertThat(result).isEqualTo(Result.CONTEXT_RESET);
    assertThat(target.contextCheckpointAt()).contains(NOW);
  }

  /** Typed into a customer's chat it is not a command at all — it is an owner message, recorded and
   *  pausing the bot like any other. */
  @Test
  void slashResetInACustomerChatIsJustAMessage() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-reset-inchat")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(ids.newId()).thenReturn("msg-r");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-reset-inchat", "34600111222", "/reset 34600111222"));

    assertThat(result).isEqualTo(Result.RECORDED);
    assertThat(existing.contextCheckpointAt()).isEmpty();
  }

  @Test
  void selfChatCommandToleratesWhitespaceAndCase() {
    when(processedMessages.recordIfAbsent("echo-case")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(any(BotId.class))).thenReturn(List.of());

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-case", "34600000093", "  /BOT  "));

    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    verify(conversations).findPausedByBotId(any(BotId.class));
  }

  /** The word-boundary guard, pinned by a payload that actually discriminates: "/bot34600111222"
   *  has digits immediately after the command with no separator. Weaken the guard to a bare
   *  startsWith("/bot") and the argument becomes "34600111222", a valid number — the service would
   *  hit findByBotIdAndJid and return IGNORED_NO_CONVERSATION, failing this test. A payload like
   *  "/botanica manana" would NOT discriminate: the weakened argument ("anica manana") has no
   *  digits, so IGNORED_SELF_CHAT comes back either way. */
  @Test
  void aWordMerelyStartingWithSlashBotIsNotTheCommand() {
    when(processedMessages.recordIfAbsent("echo-botanic")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(clock.now()).thenReturn(NOW);

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-botanic", "34600000093", "/bot34600111222"));

    assertThat(result).isEqualTo(Result.IGNORED_SELF_CHAT);
    verify(conversations, never()).findPausedByBotId(any());
    verify(conversations, never()).save(any());
  }

  @Test
  void slashBotInACustomerChatIsJustAMessageNow() {
    Conversation existing = Conversation.start(
        ConversationId.of("c-1"), BotId.of("bot-1"),
        WhatsappJid.of("34600111222@s.whatsapp.net"), NOW.minusSeconds(600));

    when(processedMessages.recordIfAbsent("echo-inchat")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(ids.newId()).thenReturn("msg-i");
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.of(existing));

    Result result = service.ingest(
        new Command("PNID_1", null, "echo-inchat", "34600111222", "/bot"));

    assertThat(result).isEqualTo(Result.RECORDED);
    assertThat(existing.messages()).hasSize(1);
    assertThat(existing.messages().get(0).content()).isEqualTo("/bot");
    assertThat(existing.isBotPaused()).isTrue();
    verify(conversations, never()).findPausedByBotId(any());
  }

  /** Spec 2026-09-09 §3: bare /bot resumes only threads NOT paused by a muted contact — the
   *  repository query already excludes them; here we prove the service never unmutes anyone. */
  @Test
  void bareBotCommandNeverTouchesTheContactList() {
    Bot bot = botWithOwnNumber();
    Conversation handoffPaused = Conversation.start(ConversationId.of("c-1"), bot.id(),
        WhatsappJid.of("34600000001@s.whatsapp.net"), NOW);
    handoffPaused.pauseBot(NOW);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(bot));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(clock.now()).thenReturn(NOW);
    when(conversations.findPausedByBotId(bot.id())).thenReturn(List.of(handoffPaused));

    service.ingest(new Command("PNID_1", null, "echo-20", "34600000093", "/bot"));

    assertThat(handoffPaused.isBotPaused()).isFalse();
    verifyNoInteractions(contacts);
  }

  /** /bot <number> on a contact-paused thread unmutes that one contact. */
  @Test
  void namedBotCommandOnAContactPausedThreadUnmutesTheContact() {
    Bot bot = botWithOwnNumber();
    E164Phone phone = E164Phone.of("+34600000001");
    Conversation muted = Conversation.start(ConversationId.of("c-1"), bot.id(),
        WhatsappJid.of("34600000001@s.whatsapp.net"), NOW);
    muted.pauseForContact(NOW);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(bot));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(clock.now()).thenReturn(NOW);
    when(conversations.findByBotIdAndJid(bot.id(), muted.jid())).thenReturn(Optional.of(muted));
    when(contacts.find(bot.id(), phone)).thenReturn(Optional.of(
        BotContact.create(bot.id(), phone, null, BotContact.Source.MANUAL, true, NOW)));

    service.ingest(new Command("PNID_1", null, "echo-21", "34600000093", "/bot +34 600 000 001"));

    assertThat(muted.isBotPaused()).isFalse();
    assertThat(muted.isPausedByContact()).isFalse();
    ArgumentCaptor<BotContact> saved = ArgumentCaptor.forClass(BotContact.class);
    verify(contacts).save(saved.capture());
    assertThat(saved.getValue().muted()).isFalse();
  }

  @Test void configuredSelfChatNeverDependsOnLearnedDigits() {
    when(processedMessages.recordIfAbsent("self")).thenReturn(true);
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(clock.now()).thenReturn(NOW);
    var result = service.ingest(new Command("PNID_1", null, "self", "34999", "/bot", true));
    assertThat(result).isEqualTo(Result.IGNORED_NO_CONVERSATION);
    verify(conversations).findPausedByBotId(any());
    verify(conversations, never()).save(any());
  }
}
