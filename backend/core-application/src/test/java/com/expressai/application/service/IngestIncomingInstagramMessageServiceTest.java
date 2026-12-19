package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase.Command;
import com.expressai.application.port.in.IngestIncomingInstagramMessageUseCase.IngestResult;
import com.expressai.application.port.out.AccountUsageRepository;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.ProcessedMessageStore;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.service.support.BotKnowledgeLoader;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IngestIncomingInstagramMessageServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-09T10:00:00Z");
  private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final String BOT_IG_ID = "17841400000000000";
  private static final String CUSTOMER_IGSID = "9876543210";

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private ProcessedMessageStore processedMessages;
  @Mock private InstagramGateway instagram;
  @Mock private AiGateway ai;
  // Real loader over mocked ports (Mockito can't instrument the concrete class on this JVM).
  @Mock private BotAssetRepository botAssets;
  @Mock private BotDocumentStorageGateway botDocumentStorage;
  @Mock private FoodOrderingToolkit foodOrdering;
  @Mock private SubscriptionRepository subscriptions;
  @Mock private AccountUsageRepository accountUsage;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private IngestIncomingInstagramMessageService service;

  @BeforeEach
  void setUp() {
    BotKnowledgeLoader knowledgeLoader = new BotKnowledgeLoader(botAssets, botDocumentStorage);
    service = new IngestIncomingInstagramMessageService(
        bots, conversations, processedMessages, instagram, ai, knowledgeLoader, foodOrdering,
        com.expressai.application.plan.PlanResolver.of(subscriptions, com.expressai.domain.enums.Plan.FREE),
        accountUsage, ids, clock, ZONE, (b, t, d) -> {});
    lenient().when(foodOrdering.isStripeReady(any())).thenReturn(false);
    lenient().when(clock.now()).thenReturn(NOW);
    AtomicInteger seq = new AtomicInteger();
    lenient().when(ids.newId()).thenAnswer(inv -> "id-" + seq.incrementAndGet());
    lenient().when(processedMessages.recordIfAbsent(anyString())).thenReturn(true);
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(subscriptions.findByUserId(OWNER)).thenReturn(Optional.empty());
    lenient().when(accountUsage.currentUsage(eq(OWNER), anyString())).thenReturn(0);
    lenient().when(botAssets.findDocumentsByBotId(BOT_ID)).thenReturn(List.of());
  }

  private Bot connectedBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "friendly cook", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM), NOW);
    bot.connectInstagram(BOT_IG_ID, "casaejemplo", "IG_TOKEN", NOW.plusSeconds(5_184_000), NOW);
    bot.changeReplyMode(ReplyMode.ALL, NOW);
    return bot;
  }

  private static Command text(String mid, String text) {
    return new Command(BOT_IG_ID, mid, CUSTOMER_IGSID, text);
  }

  @Test
  void duplicateMessageIsIgnored() {
    when(processedMessages.recordIfAbsent("mid.dup")).thenReturn(false);

    assertThat(service.ingest(text("mid.dup", "hola"))).isEqualTo(IngestResult.IGNORED_DUPLICATE);
    verifyNoInteractions(bots, ai, instagram);
  }

  @Test
  void unknownAccountIsIgnored() {
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.empty());

    assertThat(service.ingest(text("mid.1", "hola"))).isEqualTo(IngestResult.IGNORED_NO_BOT);
    verifyNoInteractions(ai, instagram);
  }

  @Test
  void repliesWithAiAndPersistsBothSides() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername("IG_TOKEN", CUSTOMER_IGSID)).thenReturn(Optional.of("cliente1"));
    when(ai.processMessage(any())).thenReturn(new AiResult("¡Hola! Hoy hay feijoada.", List.of()));
    when(instagram.sendText("IG_TOKEN", CUSTOMER_IGSID, "¡Hola! Hoy hay feijoada."))
        .thenReturn("mid.reply");

    IngestResult result = service.ingest(text("mid.2", "¿qué hay hoy?"));

    assertThat(result).isEqualTo(IngestResult.REPLIED);
    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCap.capture());
    Conversation conv = convCap.getValue();
    assertThat(conv.channel()).isEqualTo(ConversationChannel.INSTAGRAM);
    assertThat(conv.jid()).isEqualTo(WhatsappJid.ofInstagram(CUSTOMER_IGSID));
    assertThat(conv.externalUsername()).contains("cliente1");
    assertThat(conv.messages()).extracting(Message::role)
        .containsExactly(MessageRole.USER, MessageRole.ASSISTANT);
    // The sent mid is recorded so the webhook echo of our own reply is dropped.
    verify(processedMessages).recordIfAbsent("mid.reply");
    verify(conversations).attachWabaMessageId(any(), eq("mid.reply"));
  }

  @Test
  void accountWithNoSubscriptionAndDefaultBusinessGetsAiReplyPastMessage100() {
    BotKnowledgeLoader knowledgeLoader = new BotKnowledgeLoader(botAssets, botDocumentStorage);
    IngestIncomingInstagramMessageService businessService = new IngestIncomingInstagramMessageService(
        bots, conversations, processedMessages, instagram, ai, knowledgeLoader, foodOrdering,
        com.expressai.application.plan.PlanResolver.of(subscriptions, com.expressai.domain.enums.Plan.BUSINESS),
        accountUsage, ids, clock, ZONE, (b, t, d) -> {});

    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername("IG_TOKEN", CUSTOMER_IGSID)).thenReturn(Optional.of("cliente1"));
    when(ai.processMessage(any())).thenReturn(new AiResult("¡Hola! Hoy hay feijoada.", List.of()));
    when(instagram.sendText("IG_TOKEN", CUSTOMER_IGSID, "¡Hola! Hoy hay feijoada."))
        .thenReturn("mid.reply");

    IngestResult result = businessService.ingest(text("mid.101", "¿qué hay hoy?"));

    assertThat(result).isEqualTo(IngestResult.REPLIED);
    verify(ai).processMessage(any());
  }

  @Test
  void anOwnKeyOverTheAllowanceStillRepliesWithAi() {
    service.setSpendGuard(new com.expressai.application.spend.SpendGuard() {
      @Override public boolean platformCapReached(String botId) { return true; }
      @Override public boolean canSpend(String botId, com.expressai.domain.enums.AiProvider p) {
        return true;
      }
    });
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername("IG_TOKEN", CUSTOMER_IGSID)).thenReturn(Optional.empty());
    when(ai.processMessage(any())).thenReturn(new AiResult("Con mi clave", List.of()));
    when(instagram.sendText("IG_TOKEN", CUSTOMER_IGSID, "Con mi clave")).thenReturn("mid.r");

    assertThat(service.ingest(text("mid.k", "hola"))).isEqualTo(IngestResult.REPLIED);
  }

  @Test
  void aRefusalDuringTheAiCallNoticesTheCustomerOnce() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername("IG_TOKEN", CUSTOMER_IGSID)).thenReturn(Optional.empty());
    when(ai.processMessage(any())).thenThrow(new com.expressai.application.spend.SpendCapReachedException("b1",
        com.expressai.domain.enums.AiProvider.ANTHROPIC));
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString())).thenReturn("mid.n");

    assertThat(service.ingest(text("mid.f", "hola"))).isEqualTo(IngestResult.SPEND_CAP_NOTIFIED);
    verify(instagram).sendText("IG_TOKEN", CUSTOMER_IGSID,
        com.expressai.application.spend.SpendCapNotice.text(bot.language()));
  }

  @Test
  void paymentToolCallsAreDispatchedAndTheLinkReplyIsSent() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername(anyString(), anyString())).thenReturn(Optional.empty());
    AiGateway.ToolCall pledgeCall =
        new AiGateway.ToolCall("record_pledge", java.util.Map.of("rations", 2));
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(pledgeCall)));
    when(foodOrdering.handleRecordPledge(eq(bot), any(), eq(pledgeCall)))
        .thenReturn(new AiGateway.ToolResult("record_pledge", "PAYMENT LINK: https://pay/x"));
    when(ai.processWithToolResults(any(), any()))
        .thenReturn("¡Anotado! 2 raciones. Paga aquí: https://pay/x");
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.pay");

    IngestResult result = service.ingest(text("mid.tool", "quiero 2 marmitas"));

    assertThat(result).isEqualTo(IngestResult.REPLIED);
    verify(foodOrdering).handleRecordPledge(eq(bot), any(), eq(pledgeCall));
    verify(instagram).sendText("IG_TOKEN", CUSTOMER_IGSID,
        "¡Anotado! 2 raciones. Paga aquí: https://pay/x");
  }

  @Test
  void requestHumanHandoffToolIsDispatchedAndPausesTheBot() {
    // F1 fix: request_human_handoff is unconditional in AnthropicAiGateway.buildTools, so it can
    // be offered on Instagram too — without this dispatch case, an Instagram customer asking for
    // a person would trigger a tool call that silently no-ops (falls to "Unknown tool: ...").
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername(anyString(), anyString())).thenReturn(Optional.empty());
    AiGateway.ToolCall handoffCall = new AiGateway.ToolCall(
        "request_human_handoff", java.util.Map.of("reason", "Quiere hablar con una persona"));
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(handoffCall)));
    when(ai.processWithToolResults(any(), any()))
        .thenReturn("Una persona se pondrá en contacto aquí mismo.");
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.handoff");

    IngestResult result = service.ingest(text("mid.handoff", "quiero hablar con una persona"));

    assertThat(result).isEqualTo(IngestResult.REPLIED);
    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations, org.mockito.Mockito.atLeastOnce()).save(convCap.capture());
    Conversation lastSaved = convCap.getAllValues().get(convCap.getAllValues().size() - 1);
    assertThat(lastSaved.isBotPaused()).isTrue();
    assertThat(lastSaved.messages()).extracting(Message::content)
        .anyMatch(c -> c.contains("Quiere hablar con una persona"));
    verify(foodOrdering, never()).handleRecordPledge(any(), any(), any());
  }

  @Test
  void rememberCustomerFactIsDispatchedOnInstagramToo() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername(anyString(), anyString())).thenReturn(Optional.empty());
    AiGateway.ToolCall remember = new AiGateway.ToolCall("remember_customer_fact",
        java.util.Map.of("facts", List.of(java.util.Map.of("key", "allergies", "value", "nuts"))));
    when(ai.processMessage(any())).thenReturn(new AiResult(null, List.of(remember)));
    when(ai.processWithToolResults(any(), any())).thenReturn("Anotado: alergia a frutos secos.");
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.mem");

    IngestResult result = service.ingest(text("mid.mem", "soy alérgico a los frutos secos"));

    assertThat(result).isEqualTo(IngestResult.REPLIED);
    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations, org.mockito.Mockito.atLeastOnce()).save(convCap.capture());
    Conversation lastSaved = convCap.getAllValues().get(convCap.getAllValues().size() - 1);
    assertThat(lastSaved.customerMemory().orElseThrow().valueOf("allergies")).contains("nuts");
    ArgumentCaptor<AiGateway.AiRequest> followUpRequest =
        ArgumentCaptor.forClass(AiGateway.AiRequest.class);
    verify(ai).processWithToolResults(followUpRequest.capture(), any());
    // The follow-up turn must carry the fact the tool JUST saved, not the pre-tool request.
    assertThat(followUpRequest.getValue().customerMemoryContext()).contains("- allergies: nuts");
  }

  @Test
  void instagramRequestCarriesTheCustomerMemorySection() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    Conversation existing = Conversation.startInstagram(
        ConversationId.of("c-ig"), BOT_ID, WhatsappJid.ofInstagram(CUSTOMER_IGSID),
        Instant.parse("2026-09-01T10:00:00Z"));
    existing.rememberFact("name", "Marta", Instant.parse("2026-09-01T10:01:00Z"));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.of(existing));
    when(ai.processMessage(any())).thenReturn(new AiResult("¡Hola Marta!", List.of()));
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.hi");

    service.ingest(text("mid.hi", "hola"));

    ArgumentCaptor<AiGateway.AiRequest> req = ArgumentCaptor.forClass(AiGateway.AiRequest.class);
    verify(ai).processMessage(req.capture());
    assertThat(req.getValue().customerMemoryContext()).contains("\n- name: Marta");
  }

  @Test
  void nonAllReplyModeRecordsInboundWithoutReplying() {
    Bot bot = connectedBot();
    bot.changeReplyMode(ReplyMode.WHITELIST, NOW);
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername(anyString(), anyString())).thenReturn(Optional.empty());

    IngestResult result = service.ingest(text("mid.3", "hola"));

    assertThat(result).isEqualTo(IngestResult.IGNORED_REPLY_MODE);
    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCap.capture());
    assertThat(convCap.getValue().messages()).hasSize(1);
    verifyNoInteractions(ai);
    verify(instagram, never()).sendText(anyString(), anyString(), anyString());
  }

  @Test
  void pausedConversationRecordsInboundWithoutReplying() {
    Bot bot = connectedBot();
    Conversation paused = Conversation.startInstagram(
        ConversationId.of("c-1"), BOT_ID, WhatsappJid.ofInstagram(CUSTOMER_IGSID), NOW);
    paused.pauseBot(NOW);
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, paused.jid())).thenReturn(Optional.of(paused));

    IngestResult result = service.ingest(text("mid.4", "hola"));

    assertThat(result).isEqualTo(IngestResult.IGNORED_BOT_PAUSED);
    verifyNoInteractions(ai);
    verify(instagram, never()).sendText(anyString(), anyString(), anyString());
  }

  @Test
  void attachmentIsRecordedAsPlaceholderWithoutAiReply() {
    Bot bot = connectedBot();
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.empty());
    when(instagram.fetchUsername(anyString(), anyString())).thenReturn(Optional.empty());

    IngestResult result = service.ingest(text("mid.5", null));

    assertThat(result).isEqualTo(IngestResult.RECORDED_ONLY);
    ArgumentCaptor<Conversation> convCap = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(convCap.capture());
    assertThat(convCap.getValue().messages())
        .extracting(Message::content)
        .containsExactly(IngestIncomingInstagramMessageService.ATTACHMENT_PLACEHOLDER);
    verifyNoInteractions(ai);
  }

  @Test
  void dailyLimitCrossingNotifiesOnceAndSkipsAi() {
    Bot bot = connectedBot();
    bot.setDailyMessageLimit(1, NOW);
    Conversation conv = Conversation.startInstagram(
        ConversationId.of("c-1"), BOT_ID, WhatsappJid.ofInstagram(CUSTOMER_IGSID), NOW);
    conv.appendUserMessage(com.expressai.domain.id.MessageId.of("m-prev"), "earlier today",
        NOW.minusSeconds(600));
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(bot));
    when(conversations.findByBotIdAndJid(BOT_ID, conv.jid())).thenReturn(Optional.of(conv));
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.notice");

    IngestResult result = service.ingest(text("mid.6", "hola otra vez"));

    assertThat(result).isEqualTo(IngestResult.DAILY_LIMIT_NOTIFIED);
    verifyNoInteractions(ai);
  }

  @Test
  void aSupervisorNoteRidesOneInstagramTurnThenIsConsumed() {
    when(bots.findByInstagramUserId(BOT_IG_ID)).thenReturn(Optional.of(connectedBot()));
    Instant leftAt = NOW.minusSeconds(60);
    Conversation existing = Conversation.startInstagram(
        ConversationId.of("c-ig"), BOT_ID, WhatsappJid.ofInstagram(CUSTOMER_IGSID),
        NOW.minusSeconds(90_000));
    existing.leaveSupervisorNote("apologise first", leftAt);
    when(conversations.findByBotIdAndJid(eq(BOT_ID), any())).thenReturn(Optional.of(existing));
    when(ai.processMessage(any())).thenReturn(new AiResult("Hola", List.of()));
    when(instagram.sendText(eq("IG_TOKEN"), eq(CUSTOMER_IGSID), anyString()))
        .thenReturn("mid.note");

    service.ingest(text("mid.note", "hola"));

    ArgumentCaptor<AiGateway.AiRequest> req = ArgumentCaptor.forClass(AiGateway.AiRequest.class);
    verify(ai).processMessage(req.capture());
    assertThat(req.getValue().supervisorNoteContext()).contains("apologise first");
    verify(conversations).clearSupervisorNote(ConversationId.of("c-ig"), leftAt);
  }
}
