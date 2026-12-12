package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendConversationMediaUseCase;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotDocumentStorageGateway.StoredDocument;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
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
class SendConversationMediaServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-08T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final ConversationId CONV_ID = ConversationId.of("c-1");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private WhatsappGateway whatsapp;
  @Mock private BotDocumentStorageGateway storage;
  @Mock private Clock clock;

  private final IdGenerator ids = new IdGenerator() {
    private final AtomicInteger seq = new AtomicInteger();
    @Override public String newId() { return "id-" + seq.incrementAndGet(); }
  };

  private SendConversationMediaUseCase useCase;
  private Bot bot;
  private Conversation conversation;

  @BeforeEach
  void setUp() {
    useCase = new SendConversationMediaService(
        bots, conversations, processedMessages, whatsapp, storage, ids, clock);
    bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    bot.attachWhatsappPhoneNumber("PNID", "+15551234567", NOW);
    conversation = Conversation.start(
        CONV_ID, BOT_ID, WhatsappJid.of("5511999999999@s.whatsapp.net"), NOW);
  }

  @Test
  void sendImageUploadsArchivesPersistsAndSends() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.uploadMedia(eq("PNID"), any(), eq("image/jpeg"), eq("foto.jpg")))
        .thenReturn("MEDIA_1");
    when(storage.upload(any())).thenReturn(new StoredDocument("b-1/chat-media/x", "https://s3/x"));
    when(whatsapp.sendImage(eq("PNID"), eq(conversation.jid()), eq("MEDIA_1"), eq("mira esto")))
        .thenReturn("wamid.media-1");

    Message sent = useCase.send(new SendConversationMediaUseCase.Command(
        OWNER, CONV_ID, "JPEG".getBytes(), "image/jpeg", "foto.jpg", "mira esto"));

    assertThat(sent.manualReply()).isTrue();
    assertThat(sent.content()).isEqualTo("mira esto");
    assertThat(sent.mediaType()).contains(MessageMediaType.IMAGE);
    assertThat(sent.mediaStorageKey()).contains("b-1/chat-media/x");
    assertThat(conversation.isBotPaused()).isTrue();
    verify(processedMessages).recordIfAbsent("wamid.media-1");
    verify(conversations).attachWabaMessageId(sent.id(), "wamid.media-1");
  }

  @Test
  void sendDocumentWithoutCaptionUsesFilenamePlaceholderAndSendsDocument() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.uploadMedia(eq("PNID"), any(), eq("application/pdf"), eq("factura.pdf")))
        .thenReturn("MEDIA_2");
    when(storage.upload(any())).thenReturn(new StoredDocument("k2", "https://s3/k2"));
    when(whatsapp.sendDocument(
            eq("PNID"), eq(conversation.jid()), eq("MEDIA_2"), eq(null), eq("factura.pdf")))
        .thenReturn("wamid.media-2");

    Message sent = useCase.send(new SendConversationMediaUseCase.Command(
        OWNER, CONV_ID, "PDF".getBytes(), "application/pdf", "factura.pdf", null));

    assertThat(sent.mediaType()).contains(MessageMediaType.DOCUMENT);
    assertThat(sent.content()).isEqualTo("[Documento] factura.pdf");
    assertThat(sent.mediaFilename()).contains("factura.pdf");
  }

  @Test
  void sendStillPersistsWhenArchiveFails() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.uploadMedia(any(), any(), any(), any())).thenReturn("MEDIA_3");
    when(storage.upload(any())).thenThrow(new IllegalStateException("s3 down"));
    when(whatsapp.sendImage(any(), any(), eq("MEDIA_3"), any())).thenReturn("wamid.media-3");

    Message sent = useCase.send(new SendConversationMediaUseCase.Command(
        OWNER, CONV_ID, "JPEG".getBytes(), "image/jpeg", "foto.jpg", ""));

    assertThat(sent.mediaType()).contains(MessageMediaType.IMAGE);
    assertThat(sent.mediaStorageKey()).isEmpty();
  }

  @Test
  void sendRejectsUnsupportedType() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.send(new SendConversationMediaUseCase.Command(
            OWNER, CONV_ID, "EXE".getBytes(), "application/x-msdownload", "virus.exe", null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unsupported");
  }

  @Test
  void sendRejectsOversizedImage() {
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    byte[] big = new byte[5 * 1024 * 1024 + 1];
    assertThatThrownBy(() -> useCase.send(new SendConversationMediaUseCase.Command(
            OWNER, CONV_ID, big, "image/jpeg", "big.jpg", null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("5 MB");
  }
}
