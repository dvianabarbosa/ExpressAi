package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DeliverOwnerConversationAlertsUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.service.support.OwnerConversationAlerts;
import com.expressai.application.whatsapp.BurstTail;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.entity.OwnerConversationEvent.Outcome;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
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
class DeliverOwnerConversationAlertsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final WhatsappJid OWNER_JID = WhatsappJid.of("34600111222@s.whatsapp.net");
  private static final String PHONE_NUMBER_ID = "PN_1";
  private static final String WABA_ID = "waba-1";

  @Mock private OwnerConversationEventRepository events;
  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private DeliverOwnerConversationAlertsService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(ids.newId()).thenReturn("m-1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(events.tryClaim(anyString(), any())).thenReturn(true);
    service = new DeliverOwnerConversationAlertsService(
        events, bots, conversations, OwnerFixtures.delivery(conversations, whatsapp, ids), templates, ids, clock);
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(1_000_000));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34999999999", NOW.minusSeconds(1_000_000));
    bot.setWhatsappBusinessAccountId(WABA_ID, NOW.minusSeconds(1_000_000));
    bot.linkAdminPhone("34600111222", NOW.minusSeconds(1_000_000));
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(events.botIdsWithPending()).thenReturn(List.of(BOT_ID));
  }

  /** An admin thread whose owner wrote {@code secondsAgo} seconds ago (window open if < 24h). */
  private Conversation ownerThread(long secondsAgo) {
    Conversation t = Conversation.start(ConversationId.of("c-owner"), BOT_ID, OWNER_JID,
        NOW.minusSeconds(100_000));
    t.markOwnerAdmin();
    t.appendUserMessage(MessageId.of("u-owner"), "hola", NOW.minusSeconds(secondsAgo));
    // lenient: the flush-focused test below passes the thread in directly and never triggers
    // this lookup, unlike every run()-focused test that does.
    lenient().when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.of(t));
    return t;
  }

  private static OwnerConversationEvent event(String id, Kind kind, Instant at) {
    return OwnerConversationEvent.pending(id, BOT_ID, ConversationId.of("c-" + id), kind,
        "Marta", "hola", 0, null, at);
  }

  @Test
  void aBatchYoungerThanThreeMinutesWithoutAHandoffWaits() {
    ownerThread(60);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.NEW_CUSTOMER, NOW.minusSeconds(100))));

    Result result = service.run();

    assertThat(result.digestsSent()).isZero();
    verify(events, never()).tryClaim(anyString(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void aHandoffDeliversOnTheFirstTickInsideTheWindow() {
    Conversation thread = ownerThread(60);
    thread.appendAssistantMessage(MessageId.of("prior"), "answer", NOW.minusSeconds(30));
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(5))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    Result result = service.run();

    assertThat(result.digestsSent()).isEqualTo(1);
    verify(events).tryClaim("e1", NOW);
    verify(events).setOutcome(List.of("e1"), Outcome.SENT);
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), text.capture());
    assertThat(text.getValue()).contains("🙋 Marta");
    assertThat(thread.messages()).extracting(m -> m.content()).contains(text.getValue());
    verify(conversations).attachWabaMessageId(any(), eq("wamid.1"));
    thread.appendUserMessage(MessageId.of("question"), "question", NOW);
    assertThat(BurstTail.split(thread.messages()).text()).isEqualTo("question");
  }

  @Test
  void anOldEnoughBatchIsCoalescedIntoOneFreeFormDigest() {
    ownerThread(60);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.NEW_CUSTOMER, NOW.minusSeconds(400)),
        event("e2", Kind.RETURNING, NOW.minusSeconds(30))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    Result result = service.run();

    assertThat(result.digestsSent()).isEqualTo(1);
    verify(events).setOutcome(List.of("e1", "e2"), Outcome.SENT);
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), text.capture());
    assertThat(text.getValue()).contains("🆕 Marta").contains("🔁 Marta");
  }

  @Test
  void outsideTheWindowAnApprovedTemplateCarriesTheCounts() {
    ownerThread(48 * 3600);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.NEW_CUSTOMER, NOW.minusSeconds(400)),
        event("e2", Kind.HANDOFF, NOW.minusSeconds(30))));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(
        new TemplateSummary("t-1", OwnerConversationAlerts.TEMPLATE_NAME, "APPROVED", "UTILITY",
            "es", 0, 3, null, List.of(), -1, null, null, List.of(), null)));
    when(whatsapp.sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), any())).thenReturn("wamid.2");

    Result result = service.run();

    assertThat(result.digestsSent()).isEqualTo(1);
    ArgumentCaptor<TemplateMessage> msg = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), msg.capture());
    assertThat(msg.getValue().name()).isEqualTo("owner_activity_alert");
    assertThat(msg.getValue().languageCode()).isEqualTo("es");
    assertThat(msg.getValue().bodyParams()).containsExactly("2", "1", "1");
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void outsideTheWindowWithoutAnApprovedTemplateNothingIsClaimed() {
    ownerThread(48 * 3600);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(30))));
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of());

    Result result = service.run();

    assertThat(result.digestsHeld()).isEqualTo(1);
    verify(events, never()).tryClaim(anyString(), any());
  }

  @Test
  void eventsOlderThanADayAreExpiredNotDelivered() {
    ownerThread(60);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("old", Kind.NEW_CUSTOMER, NOW.minusSeconds(25 * 3600)),
        event("e1", Kind.HANDOFF, NOW.minusSeconds(30))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    Result result = service.run();

    assertThat(result.eventsExpired()).isEqualTo(1);
    verify(events).setOutcome(List.of("old"), Outcome.EXPIRED);
    verify(events).setOutcome(List.of("e1"), Outcome.SENT);
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), text.capture());
    assertThat(text.getValue()).doesNotContain("🆕");
  }

  @Test
  void aLostClaimSendsNothing() {
    ownerThread(60);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(30))));
    when(events.tryClaim("e1", NOW)).thenReturn(false);

    Result result = service.run();

    assertThat(result.digestsSent()).isZero();
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(events, never()).setOutcome(any(), any());
  }

  @Test
  void aSendThatThrowsAfterTheClaimIsRecordedFailedAndNeverRetried() {
    ownerThread(60);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(30))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString()))
        .thenThrow(new RuntimeException("waba 500"));

    Result result = service.run();

    assertThat(result.digestsFailed()).isEqualTo(1);
    verify(events).setOutcome(List.of("e1"), Outcome.FAILED);
  }

  @Test
  void aBotWithoutAnAdminThreadIsSkipped() {
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.empty());
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of());

    Result result = service.run();

    assertThat(result.botsVisited()).isZero();
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void aBotWithoutAnAdminThreadStillExpiresStaleEvents() {
    when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID))
        .thenReturn(Optional.empty());
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("old", Kind.NEW_CUSTOMER, NOW.minusSeconds(25 * 3600)),
        event("fresh", Kind.NEW_CUSTOMER, NOW.minusSeconds(30))));

    Result result = service.run();

    assertThat(result.eventsExpired()).isEqualTo(1);
    assertThat(result.botsVisited()).isZero();
    verify(events).tryClaim("old", NOW);
    verify(events).setOutcome(List.of("old"), Outcome.EXPIRED);
    verify(events, never()).tryClaim(eq("fresh"), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void flushDeliversEverythingPendingFreeFormWithoutWaiting() {
    Conversation thread = ownerThread(1);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.NEW_CUSTOMER, NOW.minusSeconds(10))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    service.flush(bot, thread, NOW);

    verify(events).tryClaim("e1", NOW);
    verify(events).setOutcome(List.of("e1"), Outcome.SENT);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString());
    verify(templates, never()).listTemplates(any());
  }

  /** A phone that was replaced or unlinked keeps its OWNER_ADMIN kind and can be the newest. */
  private Conversation formerOwnerThread() {
    Conversation t = Conversation.start(ConversationId.of("c-former"), BOT_ID,
        WhatsappJid.of("34999000111@s.whatsapp.net"), NOW.minusSeconds(100_000));
    t.markOwnerAdmin();
    t.appendUserMessage(MessageId.of("u-former"), "hola", NOW.minusSeconds(60));
    lenient().when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.of(t));
    return t;
  }

  @Test
  void customerAlertsGoToTheReplacementPhoneNeverToTheFormerOne() {
    ownerThread(60);
    Conversation former = formerOwnerThread();
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(5))));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString())).thenReturn("wamid.1");

    assertThat(service.run().digestsSent()).isEqualTo(1);

    verify(whatsapp, never()).sendText(any(), eq(former.jid()), any());
    assertThat(former.messages()).hasSize(1);
  }

  @Test
  void alertsStillWaitingWhenThePhoneIsUnlinkedAreNotSentToIt() {
    bot.unlinkAdminPhone(NOW);
    Conversation former = formerOwnerThread();
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(
        event("e1", Kind.HANDOFF, NOW.minusSeconds(5))));

    assertThat(service.run().digestsSent()).isZero();

    org.mockito.Mockito.verifyNoInteractions(whatsapp);
    assertThat(former.messages()).hasSize(1);
  }

  @Test void inactiveAssistantHandoffUsesAccountWindowAndManagerNumber() {
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock,
        NOW.minusSeconds(3600));
    service = new DeliverOwnerConversationAlertsService(
        events, bots, conversations, delivery, templates, ids, clock);
    when(events.findPendingByBot(BOT_ID)).thenReturn(List.of(event("h", Kind.HANDOFF, NOW)));
    assertThat(service.run().digestsSent()).isOne();
    verify(whatsapp).sendText(eq("manager"), eq(OWNER_JID),
        org.mockito.ArgumentMatchers.startsWith("*Ana*\n"));
    verify(templates, never()).listTemplates(any());
  }
}
