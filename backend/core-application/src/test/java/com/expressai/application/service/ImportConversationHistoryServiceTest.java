package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ImportConversationHistoryUseCase.Command;
import com.expressai.application.port.in.ImportConversationHistoryUseCase.HistoryMessage;
import com.expressai.application.port.in.ImportConversationHistoryUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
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
class ImportConversationHistoryServiceTest {

  private static final Instant T1 = Instant.parse("2026-06-20T09:00:00Z");
  private static final Instant T2 = Instant.parse("2026-06-20T09:05:00Z");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private ImportConversationHistoryService service;

  @BeforeEach
  void setUp() {
    service = new ImportConversationHistoryService(
        bots, conversations, processedMessages, ids, clock, (b, t, d) -> {});
  }

  private static Bot connectedBot() {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("user-1"), "n", "p", T1);
    bot.attachWhatsappPhoneNumber("PNID_1", null, T1);
    return bot;
  }

  /** Stored with "+" and spaces the way Meta's display_phone_number does; a history thread id is
   *  bare digits, so the comparison has to normalise both sides. */
  private static Bot botWithOwnNumber() {
    Bot bot = Bot.create(BotId.of("bot-1"), UserId.of("user-1"), "n", "p", T1);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34 600 000 093", T1);
    return bot;
  }

  /** The owner's "Message yourself" chat must never be imported as a contact. Its thread id is the
   *  bot's own number, and the controller's fromBusiness check (from != thread.id) is FALSE there,
   *  so without this guard the owner's private notes land as USER messages in a phantom customer
   *  thread — a permanent broadcast recipient and weekly-metrics contact. */
  @Test
  void skipsTheOwnersOwnSelfChatThread() {
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(botWithOwnNumber()));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(ids.newId()).thenReturn("m1");
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.importHistory(new Command("PNID_1", List.of(
        new HistoryMessage("34600000093", "wamid-self", false, "recordar: pedir cajas", T1),
        new HistoryMessage("34600111222", "wamid-cust", false, "Hola", T2))));

    assertThat(result.imported()).isEqualTo(1);
    assertThat(result.skipped()).isEqualTo(1);

    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    assertThat(captor.getAllValues()).hasSize(1);
    Conversation saved = captor.getValue();
    assertThat(saved.jid().value()).isEqualTo("34600111222@s.whatsapp.net");
    assertThat(saved.messages()).hasSize(1);
  }

  /** A bot that has not learned its own number yet cannot exclude anything — the guard must not
   *  turn a null own-number into a match that swallows real customers. */
  @Test
  void aBotWithNoOwnNumberStillImportsEveryThread() {
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(ids.newId()).thenReturn("m1");
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.importHistory(new Command("PNID_1", List.of(
        new HistoryMessage("34600111222", "wamid-cust", false, "Hola", T1))));

    assertThat(result.imported()).isEqualTo(1);
    assertThat(result.skipped()).isZero();
    verify(conversations).save(any(Conversation.class));
  }

  @Test
  void backfillsInboundAsUserAndOwnerSentAsOwner() {
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(ids.newId()).thenReturn("m1", "m2");
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    Result result = service.importHistory(new Command("PNID_1", List.of(
        new HistoryMessage("34600111222", "wamid-in", false, "Hola", T1),
        new HistoryMessage("34600111222", "wamid-out", true, "Buenas, dime", T2))));

    assertThat(result.imported()).isEqualTo(2);
    assertThat(result.skipped()).isZero();

    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    Conversation saved = captor.getValue();
    assertThat(saved.messages()).extracting(m -> m.role())
        .containsExactly(MessageRole.USER, MessageRole.OWNER);
  }

  @Test
  void backfillNeverPausesTheBot() {
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(processedMessages.recordIfAbsent(any())).thenReturn(true);
    when(ids.newId()).thenReturn("m1", "m2");
    when(conversations.findByBotIdAndJid(any(BotId.class), any(WhatsappJid.class)))
        .thenReturn(Optional.empty());

    service.importHistory(new Command("PNID_1", List.of(
        new HistoryMessage("34600111222", "wamid-in", false, "Hola", T1),
        new HistoryMessage("34600111222", "wamid-out", true, "Buenas, dime", T2))));

    ArgumentCaptor<Conversation> captor = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(captor.capture());
    assertThat(captor.getValue().isBotPaused()).isFalse();
  }

  @Test
  void skipsDuplicatesAndBlanks() {
    when(bots.findByWhatsappPhoneNumberId("PNID_1")).thenReturn(Optional.of(connectedBot()));
    when(processedMessages.recordIfAbsent("wamid-dup")).thenReturn(false);

    Result result = service.importHistory(new Command("PNID_1", List.of(
        new HistoryMessage("34600111222", "wamid-dup", false, "dup", T1),
        new HistoryMessage("34600111222", "wamid-blank", false, "  ", T2))));

    assertThat(result.imported()).isZero();
    assertThat(result.skipped()).isEqualTo(2);
    verify(conversations, never()).save(any());
  }

  @Test
  void noBotForNumberSkipsEverything() {
    when(bots.findByWhatsappPhoneNumberId("PNID_X")).thenReturn(Optional.empty());

    Result result = service.importHistory(new Command("PNID_X", List.of(
        new HistoryMessage("34600111222", "w1", false, "hi", T1))));

    assertThat(result.imported()).isZero();
    assertThat(result.skipped()).isEqualTo(1);
    verify(conversations, never()).save(any());
  }
}
