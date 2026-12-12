package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendContactBroadcastUseCase.Command;
import com.expressai.application.port.in.SendContactBroadcastUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyValueFeedGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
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

class SendContactBroadcastServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private ConversationRepository conversations;
  private WhatsappGateway whatsapp;
  private DailyValueFeedGateway feed;
  private com.expressai.application.port.out.TemplateHeaderImageRepository headerImages;
  private com.expressai.application.port.out.BotDocumentStorageGateway storage;
  private SendContactBroadcastService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    conversations = mock(ConversationRepository.class);
    whatsapp = mock(WhatsappGateway.class);
    feed = mock(DailyValueFeedGateway.class);
    headerImages = mock(com.expressai.application.port.out.TemplateHeaderImageRepository.class);
    storage = mock(com.expressai.application.port.out.BotDocumentStorageGateway.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(conversations.save(any())).thenAnswer(i -> i.getArgument(0));
    when(whatsapp.sendTemplate(anyString(), any(), any())).thenReturn("wamid_x");
    when(headerImages.findByBotIdAndTemplateName(any(), anyString()))
        .thenReturn(java.util.Optional.empty());
    com.expressai.application.port.out.TemplateButtonActionRepository buttonActions =
        mock(com.expressai.application.port.out.TemplateButtonActionRepository.class);
    when(buttonActions.findByBotIdAndTemplateName(any(), anyString())).thenReturn(java.util.List.of());
    com.expressai.application.port.out.ProcessedMessageStore processedMessages =
        mock(com.expressai.application.port.out.ProcessedMessageStore.class);
    service = new SendContactBroadcastService(
        bots, conversations, whatsapp, feed, buttonActions,
        new TemplateHeaderImageMediaUploader(headerImages, storage, whatsapp),
        processedMessages, ids, clock);
  }

  private Bot bot(boolean batch) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.setDailyReminderTemplate("ana_pedido_lote_diario", "es", List.of(Bot.TEMPLATE_PARAM_FEED), NOW);
    bot.setDailyReminderFeedUrl("https://x/today.txt", NOW);
    if (batch) bot.configureBatchPreorder(true, 10, NOW);
    return bot;
  }

  private Conversation convo(String id, String num) {
    return Conversation.start(ConversationId.of(id), BOT_ID, WhatsappJid.of(num + "@s.whatsapp.net"), NOW);
  }

  @Test
  void sendsTemplateToEveryContactWithPledgeButtonsWhenBatchOn() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(true)));
    when(feed.fetchTodayValue(any())).thenReturn(Optional.of("Strogonoff de pollo"));
    Conversation first = convo("c1", "34600000001");
    when(conversations.findByBotId(BOT_ID))
        .thenReturn(List.of(first, convo("c2", "34600000002")));

    Result result = service.run(new Command(OWNER, BOT_ID));

    assertThat(result.totalContacts()).isEqualTo(2);
    assertThat(result.sent()).isEqualTo(2);

    ArgumentCaptor<WhatsappGateway.TemplateMessage> tmpl =
        ArgumentCaptor.forClass(WhatsappGateway.TemplateMessage.class);
    verify(whatsapp, org.mockito.Mockito.times(2)).sendTemplate(eq("pnid_1"), any(), tmpl.capture());
    assertThat(tmpl.getValue().bodyParams()).containsExactly("Strogonoff de pollo");
    assertThat(tmpl.getValue().quickReplyPayloads()).containsExactly("PLEDGE_1", "PLEDGE_2");
    org.assertj.core.api.Assertions.assertThat(first.messages().get(first.messages().size() - 1).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.BULK);
  }

  @Test
  void skipsPausedConversations() {
    Bot bot = bot(false);
    Conversation paused = convo("c1", "34600000001");
    paused.pauseBot(NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(feed.fetchTodayValue(any())).thenReturn(Optional.of("dish"));
    when(conversations.findByBotId(BOT_ID)).thenReturn(List.of(paused, convo("c2", "34600000002")));

    Result result = service.run(new Command(OWNER, BOT_ID));

    assertThat(result.totalContacts()).isEqualTo(2);
    assertThat(result.sent()).isEqualTo(1);
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot(false)));
    assertThatThrownBy(() -> service.run(new Command(UserId.of("intruder"), BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void failsWhenNoTemplateConfigured() {
    Bot noTemplate = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    noTemplate.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(noTemplate));
    assertThatThrownBy(() -> service.run(new Command(OWNER, BOT_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("template");
  }
}
