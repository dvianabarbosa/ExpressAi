package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendAnnouncementUseCase.Command;
import com.expressai.application.port.in.SendAnnouncementUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.BroadcastRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastRecipientId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SendAnnouncementServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private ConversationRepository conversations;
  private BroadcastRepository broadcasts;
  private WhatsappGateway whatsapp;
  private com.expressai.application.port.out.TemplateHeaderImageRepository headerImages;
  private com.expressai.application.port.out.BotDocumentStorageGateway storage;
  private SendAnnouncementService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    conversations = mock(ConversationRepository.class);
    broadcasts = mock(BroadcastRepository.class);
    whatsapp = mock(WhatsappGateway.class);
    headerImages = mock(com.expressai.application.port.out.TemplateHeaderImageRepository.class);
    storage = mock(com.expressai.application.port.out.BotDocumentStorageGateway.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    when(broadcasts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(whatsapp.sendTemplate(anyString(), any(), any())).thenReturn("wamid_x");
    when(headerImages.findByBotIdAndTemplateName(any(), anyString()))
        .thenReturn(Optional.empty());
    com.expressai.application.port.out.TemplateButtonActionRepository buttonActions =
        mock(com.expressai.application.port.out.TemplateButtonActionRepository.class);
    when(buttonActions.findByBotIdAndTemplateName(any(), anyString())).thenReturn(java.util.List.of());
    com.expressai.application.port.out.ProcessedMessageStore processedMessages =
        mock(com.expressai.application.port.out.ProcessedMessageStore.class);
    service = new SendAnnouncementService(
        bots, conversations, broadcasts, whatsapp, buttonActions,
        new TemplateHeaderImageMediaUploader(headerImages, storage, whatsapp),
        processedMessages, ids, clock);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    return bot;
  }

  private Conversation convo(String id, String num) {
    return Conversation.start(ConversationId.of(id), BOT_ID, WhatsappJid.of(num + "@s.whatsapp.net"), NOW);
  }

  private Command command(List<String> recipientIds) {
    return new Command(OWNER, BOT_ID, "promo_junio", "es", List.of(), List.of("Ana"),
        List.of("", "MARKETING_OPT_OUT"),
        recipientIds.stream().map(ConversationId::of).toList());
  }

  @Test
  void sendsOnlyToSelectedRecipientsWithGivenParams() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation first = convo("c1", "34600000001");
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(first));
    when(conversations.findById(ConversationId.of("c2"))).thenReturn(Optional.of(convo("c2", "34600000002")));

    Result result = service.run(command(List.of("c1", "c2")));

    assertThat(result.totalRecipients()).isEqualTo(2);
    assertThat(result.sent()).isEqualTo(2);
    assertThat(result.broadcastId()).isNotNull();

    ArgumentCaptor<WhatsappGateway.TemplateMessage> tmpl =
        ArgumentCaptor.forClass(WhatsappGateway.TemplateMessage.class);
    verify(whatsapp, times(2)).sendTemplate(eq("pnid_1"), any(), tmpl.capture());
    assertThat(tmpl.getValue().name()).isEqualTo("promo_junio");
    assertThat(tmpl.getValue().bodyParams()).containsExactly("Ana");
    // The unsubscribe button's opt-out payload is attached (by index) so an inbound tap registers
    // as opt-out; blank entries are skipped by the gateway when building the actual buttons.
    assertThat(tmpl.getValue().quickReplyPayloads()).containsExactly("", "MARKETING_OPT_OUT");
    // Each recipient's wamid is correlated onto its campaign row.
    verify(broadcasts, times(2)).attachRecipientWabaMessageId(any(BroadcastRecipientId.class), eq("wamid_x"));
    org.assertj.core.api.Assertions.assertThat(first.messages().get(first.messages().size() - 1).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.BULK);
  }

  /** Defence in depth for spec 2026-09-05 v2: an unlinked owner thread is visible in the list
   *  now, so the composer could hand its id over. The owner's personal number is never a
   *  broadcast recipient — skipped like an opt-out, not counted, not recorded. */
  @Test
  void refusesAnOwnerAdminConversationEvenIfSelected() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation owner = convo("c-owner", "34600000009");
    owner.markOwnerAdmin();
    when(conversations.findById(ConversationId.of("c-owner"))).thenReturn(Optional.of(owner));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(convo("c1", "34600000001")));

    Result result = service.run(command(List.of("c-owner", "c1")));

    assertThat(result.totalRecipients()).isEqualTo(1);
    assertThat(result.sent()).isEqualTo(1);
    verify(whatsapp, times(1)).sendTemplate(eq("pnid_1"), any(), any());
  }

  @Test
  void imageHeaderTemplate_uploadsMediaOncePerRunAndAttachesIdToEverySend() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(convo("c1", "34600000001")));
    when(conversations.findById(ConversationId.of("c2"))).thenReturn(Optional.of(convo("c2", "34600000002")));
    when(headerImages.findByBotIdAndTemplateName(eq(BOT_ID), eq("promo_junio")))
        .thenReturn(Optional.of(new com.expressai.domain.entity.TemplateHeaderImage(
            BOT_ID, "promo_junio", "b_1/template-headers/promo.jpg", "image/jpeg")));
    when(storage.download("b_1/template-headers/promo.jpg")).thenReturn(new byte[] {1, 2});
    when(whatsapp.uploadMedia(eq("pnid_1"), any(), eq("image/jpeg"), eq("promo.jpg")))
        .thenReturn("media_77");

    Result result = service.run(command(List.of("c1", "c2")));

    assertThat(result.sent()).isEqualTo(2);
    // One upload for the whole campaign, not one per recipient.
    verify(whatsapp, times(1)).uploadMedia(anyString(), any(), anyString(), anyString());
    ArgumentCaptor<WhatsappGateway.TemplateMessage> tmpl =
        ArgumentCaptor.forClass(WhatsappGateway.TemplateMessage.class);
    verify(whatsapp, times(2)).sendTemplate(eq("pnid_1"), any(), tmpl.capture());
    assertThat(tmpl.getAllValues()).allSatisfy(m -> {
      assertThat(m.headerImageMediaId()).isEqualTo("media_77");
      assertThat(m.headerParams()).isEmpty();
    });
  }

  @Test
  void skipsRecipientsWhoseConversationIsMissing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(convo("c1", "34600000001")));
    when(conversations.findById(ConversationId.of("gone"))).thenReturn(Optional.empty());

    Result result = service.run(command(List.of("c1", "gone")));

    assertThat(result.totalRecipients()).isEqualTo(1);
    assertThat(result.sent()).isEqualTo(1);
    verify(whatsapp, times(1)).sendTemplate(anyString(), any(), any());
  }

  @Test
  void marksRecipientFailedWhenSendThrows() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(convo("c1", "34600000001")));
    when(whatsapp.sendTemplate(anyString(), any(), any()))
        .thenThrow(new RuntimeException("recipient not on WhatsApp"));

    Result result = service.run(command(List.of("c1")));

    assertThat(result.totalRecipients()).isEqualTo(1);
    assertThat(result.sent()).isZero();
    verify(broadcasts).markRecipientFailed(any(BroadcastRecipientId.class), anyString());
    verify(broadcasts, never()).attachRecipientWabaMessageId(any(), anyString());
  }

  @Test
  void acceptedSendWithoutAnIdStillCountsForTheDashboard() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(convo("c1", "34600000001")));
    when(whatsapp.sendTemplate(anyString(), any(), any())).thenReturn(null);
    assertThat(service.run(command(List.of("c1"))).sent()).isEqualTo(1);
  }

  @Test
  void skipsMarketingOptedOutRecipients() {
    Conversation optedOut = convo("c1", "34600000001");
    optedOut.optOutOfMarketing(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findById(ConversationId.of("c1"))).thenReturn(Optional.of(optedOut));
    when(conversations.findById(ConversationId.of("c2"))).thenReturn(Optional.of(convo("c2", "34600000002")));

    Result result = service.run(command(List.of("c1", "c2")));

    // Opted-out contact is not counted, not recorded, not sent.
    assertThat(result.totalRecipients()).isEqualTo(1);
    assertThat(result.sent()).isEqualTo(1);
    verify(whatsapp, times(1)).sendTemplate(anyString(), any(), any());
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    assertThatThrownBy(() -> service.run(
        new Command(UserId.of("intruder"), BOT_ID, "promo", "es", List.of(), List.of(), List.of(),
            List.of(ConversationId.of("c1")))))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejectsEmptyRecipients() {
    assertThatThrownBy(() -> new Command(OWNER, BOT_ID, "promo", "es", List.of(), List.of(), List.of(), List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("recipient");
  }

  @Test
  void failsWhenBotHasNoWhatsappNumber() {
    Bot noNumber = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(noNumber));
    assertThatThrownBy(() -> service.run(command(List.of("c1"))))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("WhatsApp");
  }

  @Test
  void changedSelectedRecipientStopsTheWholeApprovedSend() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    var first = convo("c1", "34555");
    var second = convo("c2", "34666");
    var snapshot = new com.expressai.application.port.in.SendAnnouncementUseCase.Audience(
        "pnid_1", java.util.Map.of(first.id(), first.jid(), second.id(), second.jid()));
    when(conversations.findById(first.id())).thenReturn(Optional.of(first));
    when(conversations.findById(second.id())).thenReturn(Optional.of(convo("c2", "34777")));
    var cmd = new Command(OWNER, BOT_ID, "sale", "es", List.of(), List.of(), List.of(),
        List.of(first.id(), second.id()), snapshot);
    assertThatThrownBy(() -> service.run(cmd)).isInstanceOf(java.util.NoSuchElementException.class);
    org.mockito.Mockito.verifyNoInteractions(whatsapp, broadcasts);
  }

  @Test
  void skipsSelectedConversationsOfOtherAssistants() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    var id = ConversationId.of("other");
    when(conversations.findById(id)).thenReturn(Optional.of(Conversation.start(
        id, BotId.of("other"), WhatsappJid.of("34777@s.whatsapp.net"), NOW)));
    assertThat(service.run(command(List.of("other"))).totalRecipients()).isZero();
    org.mockito.Mockito.verifyNoInteractions(whatsapp);
  }
}
