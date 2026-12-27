package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.WebChatRelayUseCase.Delivery;
import com.expressai.application.port.in.WebChatRelayUseCase.OpenedSession;
import com.expressai.application.port.in.WebChatRelayUseCase.PostedMessage;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WebChatRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.whatsapp.BurstTail;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.WebChatMessage;
import com.expressai.domain.entity.WebChatSession;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.enums.ConversationKind;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.exception.WebChatException;
import com.expressai.domain.exception.WebChatException.Reason;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.id.WebChatSessionId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Duration;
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
class WebChatRelayServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-25T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final String ADMIN_DIGITS = "34600111222";
  private static final WhatsappJid OWNER_JID = WhatsappJid.of(ADMIN_DIGITS + "@s.whatsapp.net");
  private static final String PHONE_NUMBER_ID = "PN_1";
  private static final String WABA_ID = "waba-1";
  private static final WebChatSessionId SESSION_ID = WebChatSessionId.of("s-1");
  private static final ConversationId WEB_CONV_ID = ConversationId.of("c-web");

  @Mock private WebChatRepository chats;
  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private WebChatRelayService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    lenient().when(clock.now()).thenReturn(NOW);
    lenient().when(ids.newId()).thenReturn("id-1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(chats.claimForSend(anyLong())).thenReturn(true);
    lenient().when(chats.append(any())).thenAnswer(inv -> withSeq(inv.getArgument(0), 7L));
    lenient().when(chats.firstVisitorSeq(SESSION_ID)).thenReturn(Optional.of(7L));
    service = new WebChatRelayService(
        chats, bots, conversations, OwnerFixtures.delivery(conversations, whatsapp, ids), templates, ids, clock);
    Instant longAgo = NOW.minusSeconds(1_000_000);
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "ExpressAi", "p", longAgo);
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000093", longAgo);
    bot.setWhatsappBusinessAccountId(WABA_ID, longAgo);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), longAgo);
    bot.linkAdminPhone(ADMIN_DIGITS, longAgo);
    lenient().when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  private static WebChatMessage withSeq(WebChatMessage m, long seq) {
    return new WebChatMessage(seq, m.sessionId(), m.botId(), m.direction(), m.text(),
        m.forwardState(), m.forwardWamid(), m.createdAt());
  }

  /** The admin thread; the owner last wrote {@code secondsAgo} ago (window open if < 24h). */
  private Conversation ownerThread(long secondsAgo) {
    Conversation t = Conversation.start(ConversationId.of("c-owner"), BOT_ID, OWNER_JID,
        NOW.minusSeconds(200_000));
    t.markOwnerAdmin();
    t.appendUserMessage(MessageId.of("u-owner"), "hola", NOW.minusSeconds(secondsAgo));
    lenient().when(conversations.findByBotIdAndJid(BOT_ID, OWNER_JID)).thenReturn(Optional.of(t));
    return t;
  }

  private Conversation webThread;

  private WebChatSession session(String name, String context, Instant alertedAt) {
    WebChatSession s = new WebChatSession(SESSION_ID, BOT_ID, "K7QD", name, context,
        NOW.minusSeconds(60), NOW.minusSeconds(60), alertedAt, WEB_CONV_ID);
    lenient().when(chats.findSession(BOT_ID, SESSION_ID)).thenReturn(Optional.of(s));
    webThread = Conversation.startWeb(
        WEB_CONV_ID, BOT_ID, WhatsappJid.ofWeb(SESSION_ID.value()), NOW.minusSeconds(60));
    lenient().when(conversations.findById(WEB_CONV_ID)).thenReturn(Optional.of(webThread));
    return s;
  }

  private void approvedTemplate() {
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of(new TemplateSummary(
        "t-1", WebChatRelayService.ALERT_TEMPLATE, "APPROVED", "UTILITY", "es")));
  }

  // ── open ────────────────────────────────────────────────────────────────────

  @Test
  void openingASessionStartsAWebThreadNamedAfterTheVisitor() {
    when(ids.newId()).thenReturn("s-new", "c-new");

    OpenedSession opened = service.open(BOT_ID, "  Ana\n García ", "visitor: hi");

    ArgumentCaptor<Conversation> thread = ArgumentCaptor.forClass(Conversation.class);
    verify(conversations).save(thread.capture());
    assertThat(thread.getValue().channel()).isEqualTo(ConversationChannel.WEB);
    assertThat(thread.getValue().jid().webSessionId()).isEqualTo("s-new");
    assertThat(thread.getValue().contactName())
        .contains("Web #" + opened.code() + " · Ana García");
    ArgumentCaptor<WebChatSession> saved = ArgumentCaptor.forClass(WebChatSession.class);
    verify(chats).saveSession(saved.capture());
    assertThat(saved.getValue().visitorName()).isEqualTo("Ana García");
    assertThat(saved.getValue().context()).isEqualTo("visitor: hi");
    assertThat(saved.getValue().conversationId()).isEqualTo(ConversationId.of("c-new"));
    assertThat(opened.code()).hasSize(4).matches("[A-Z2-9]{4}");
    assertThat(opened.id().value()).isEqualTo("s-new");
  }

  /** The phone is optional: without one the visitor still reaches the dashboard. */
  @Test
  void openingNeedsNoAdminPhone() {
    bot.unlinkAdminPhone(NOW);

    OpenedSession opened = service.open(BOT_ID, null, null);

    assertThat(opened.code()).hasSize(4);
    verify(conversations, never()).findByBotIdAndJid(any(), any());
  }

  @Test
  void withoutAPhoneAPostLandsInTheDashboardThreadOnly() {
    bot.unlinkAdminPhone(NOW);
    session(null, null, null);

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "Hola, ¿me ayudáis?");

    assertThat(posted.delivery()).isEqualTo(Delivery.RECEIVED);
    ArgumentCaptor<WebChatMessage> row = ArgumentCaptor.forClass(WebChatMessage.class);
    verify(chats).append(row.capture());
    assertThat(row.getValue().forwardState()).isNull();
    assertThat(webThread.messages()).extracting(m -> m.content())
        .containsExactly("Hola, ¿me ayudáis?");
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
  }

  @Test
  void anAdminThreadOfAnotherNumberIsTreatedAsNoPhone() {
    session(null, null, null);
    Conversation stale = Conversation.start(ConversationId.of("c-old"), BOT_ID,
        WhatsappJid.of("34999000111@s.whatsapp.net"), NOW.minusSeconds(200_000));
    stale.markOwnerAdmin();
    stale.appendUserMessage(MessageId.of("u-old"), "hola", NOW.minusSeconds(60));
    lenient().when(conversations.findByBotIdAndKind(BOT_ID, ConversationKind.OWNER_ADMIN))
        .thenReturn(Optional.of(stale));

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "hi");

    assertThat(posted.delivery()).isEqualTo(Delivery.RECEIVED);
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void openingRequiresTheIntegrationsCapability() {
    bot.setCapabilities(List.of(), NOW);

    assertThatThrownBy(() -> service.open(BOT_ID, null, null))
        .isInstanceOf(CapabilityNotProvisionedException.class);
  }

  // ── post ────────────────────────────────────────────────────────────────────

  @Test
  void insideTheWindowTheMessageIsForwardedAndItsWamidStored() {
    Conversation thread = ownerThread(60);
    session("Ana", "visitor: pricing?", null);
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), anyString()))
        .thenReturn("wamid.F1");

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "  Can you automate invoices? ");

    assertThat(posted.delivery()).isEqualTo(Delivery.SENT);
    assertThat(posted.seq()).isEqualTo(7L);
    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq(PHONE_NUMBER_ID), eq(OWNER_JID), text.capture());
    assertThat(text.getValue())
        .startsWith("🌐 Web #K7QD · Ana")
        .contains("visitor: pricing?")
        .contains("Can you automate invoices?")
        .contains("Desliza este mensaje para responder");
    verify(chats).markSent(7L, "wamid.F1");
    verify(conversations).attachWabaMessageId(any(), eq("wamid.F1"));
    assertThat(thread.messages()).extracting(m -> m.content())
        .anyMatch(c -> c.contains("Can you automate invoices?"));
    assertThat(webThread.messages()).extracting(m -> m.content())
        .containsExactly("Can you automate invoices?");
  }

  @Test
  void onlyTheSessionsFirstForwardCarriesTheAiContext() {
    ownerThread(60);
    session(null, "visitor: pricing?", null);
    when(chats.firstVisitorSeq(SESSION_ID)).thenReturn(Optional.of(3L));
    when(whatsapp.sendText(any(), any(), anyString())).thenReturn("wamid.F2");

    service.post(BOT_ID, SESSION_ID, "second message");

    ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(any(), any(), text.capture());
    assertThat(text.getValue()).startsWith("🌐 Web #K7QD\n").doesNotContain("pricing?");
  }

  @Test
  void outsideTheWindowTheMessageIsHeldAndOneTemplatePingsTheOwner() {
    ownerThread(Duration.ofHours(30).toSeconds());
    session(null, null, null);
    approvedTemplate();
    when(whatsapp.sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), any())).thenReturn("wamid.T");

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "hello?");

    assertThat(posted.delivery()).isEqualTo(Delivery.QUEUED);
    verify(chats, never()).claimForSend(anyLong());
    verify(whatsapp, never()).sendText(any(), any(), any());
    ArgumentCaptor<TemplateMessage> template = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq(PHONE_NUMBER_ID), eq(OWNER_JID), template.capture());
    assertThat(template.getValue().name()).isEqualTo(WebChatRelayService.ALERT_TEMPLATE);
    ArgumentCaptor<WebChatSession> saved = ArgumentCaptor.forClass(WebChatSession.class);
    verify(chats).saveSession(saved.capture());
    assertThat(saved.getValue().alertedAt()).isEqualTo(NOW);
    assertThat(saved.getValue().lastVisitorAt()).isEqualTo(NOW);
  }

  @Test
  void anAlreadyAlertedSessionIsNotPingedAgain() {
    ownerThread(Duration.ofHours(30).toSeconds());
    session(null, null, NOW.minusSeconds(120));

    service.post(BOT_ID, SESSION_ID, "anyone?");

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(templates, never()).listTemplates(any());
  }

  @Test
  void outsideTheWindowWithoutAnApprovedTemplateTheMessageIsSilentlyHeld() {
    ownerThread(Duration.ofHours(30).toSeconds());
    session(null, null, null);
    when(templates.listTemplates(WABA_ID)).thenReturn(List.of());

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "hello?");

    assertThat(posted.delivery()).isEqualTo(Delivery.QUEUED);
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void aForwardThatLosesTheClaimIsNotSentTwice() {
    ownerThread(60);
    session(null, null, null);
    when(chats.claimForSend(7L)).thenReturn(false);

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "hi");

    assertThat(posted.delivery()).isEqualTo(Delivery.QUEUED);
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void aFailedSendIsMarkedFailedNotLeftClaimed() {
    ownerThread(60);
    session(null, null, null);
    when(whatsapp.sendText(any(), any(), anyString())).thenThrow(new RuntimeException("meta"));

    PostedMessage posted = service.post(BOT_ID, SESSION_ID, "hi");

    assertThat(posted.delivery()).isEqualTo(Delivery.QUEUED);
    verify(chats).markFailed(7L);
  }

  @Test
  void anExpiredSessionIsRefused() {
    ownerThread(60);
    WebChatSession old = new WebChatSession(SESSION_ID, BOT_ID, "K7QD", null, null,
        NOW.minus(Duration.ofDays(3)), NOW.minus(Duration.ofHours(25)), null, null);
    when(chats.findSession(BOT_ID, SESSION_ID)).thenReturn(Optional.of(old));

    assertThatThrownBy(() -> service.post(BOT_ID, SESSION_ID, "back"))
        .isInstanceOf(WebChatException.class)
        .extracting(e -> ((WebChatException) e).reason()).isEqualTo(Reason.EXPIRED);
  }

  @Test
  void anotherBotsSessionIsNotFound() {
    when(chats.findSession(BOT_ID, SESSION_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.post(BOT_ID, SESSION_ID, "hi"))
        .isInstanceOf(WebChatException.class)
        .extracting(e -> ((WebChatException) e).reason()).isEqualTo(Reason.NOT_FOUND);
  }

  @Test
  void theSessionCapStopsAFloodBeforeAnythingIsStored() {
    ownerThread(60);
    session(null, null, null);
    when(chats.countVisitorMessages(SESSION_ID))
        .thenReturn(WebChatRelayService.MAX_VISITOR_MESSAGES_PER_SESSION);

    assertThatThrownBy(() -> service.post(BOT_ID, SESSION_ID, "spam"))
        .isInstanceOf(WebChatException.class)
        .extracting(e -> ((WebChatException) e).reason()).isEqualTo(Reason.RATE_LIMITED);
    verify(chats, never()).append(any());
  }

  @Test
  void theHourlyBotCapStopsAFloodAcrossSessions() {
    ownerThread(60);
    session(null, null, null);
    when(chats.countVisitorMessagesSince(BOT_ID, NOW.minus(Duration.ofHours(1))))
        .thenReturn(WebChatRelayService.MAX_VISITOR_MESSAGES_PER_BOT_HOUR);

    assertThatThrownBy(() -> service.post(BOT_ID, SESSION_ID, "spam"))
        .isInstanceOf(WebChatException.class)
        .extracting(e -> ((WebChatException) e).reason()).isEqualTo(Reason.RATE_LIMITED);
    verify(chats, never()).append(any());
  }

  @Test
  void anOverlongMessageIsRejected() {
    assertThatThrownBy(() -> service.post(BOT_ID, SESSION_ID, "x".repeat(1_001)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  // ── owner reply ─────────────────────────────────────────────────────────────

  @Test
  void aSwipeReplyToAForwardIsAppendedToThatSessionAsTheAgent() {
    session(null, null, null);
    when(chats.findByForwardWamid(BOT_ID, "wamid.F1")).thenReturn(Optional.of(new WebChatMessage(
        7L, SESSION_ID, BOT_ID, WebChatMessage.Direction.VISITOR, "hi",
        WebChatMessage.ForwardState.SENT, "wamid.F1", NOW.minusSeconds(30))));

    boolean relayed = service.relayOwnerReply(bot, "wamid.F1", " Yes, we can! ", NOW);

    assertThat(relayed).isTrue();
    ArgumentCaptor<WebChatMessage> row = ArgumentCaptor.forClass(WebChatMessage.class);
    verify(chats).append(row.capture());
    assertThat(row.getValue().direction()).isEqualTo(WebChatMessage.Direction.AGENT);
    assertThat(row.getValue().sessionId()).isEqualTo(SESSION_ID);
    assertThat(row.getValue().text()).isEqualTo("Yes, we can!");
    assertThat(webThread.messages()).singleElement()
        .satisfies(m -> assertThat(m.content()).isEqualTo("Yes, we can!"));
  }

  // ── dashboard reply ─────────────────────────────────────────────────────────

  @Test
  void aDashboardReplyIsAppendedToTheWireLogTheWidgetPolls() {
    session(null, null, null);

    service.deliverToVisitor(webThread, "  Claro que sí  ", NOW);

    ArgumentCaptor<WebChatMessage> row = ArgumentCaptor.forClass(WebChatMessage.class);
    verify(chats).append(row.capture());
    assertThat(row.getValue().direction()).isEqualTo(WebChatMessage.Direction.AGENT);
    assertThat(row.getValue().sessionId()).isEqualTo(SESSION_ID);
    assertThat(row.getValue().text()).isEqualTo("Claro que sí");
  }

  @Test
  void aDashboardReplyToAVanishedSessionIsRefused() {
    Conversation orphan = Conversation.startWeb(
        WEB_CONV_ID, BOT_ID, WhatsappJid.ofWeb("gone"), NOW);
    when(chats.findSession(BOT_ID, WebChatSessionId.of("gone"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.deliverToVisitor(orphan, "hi", NOW))
        .isInstanceOf(WebChatException.class);
    verify(chats, never()).append(any());
  }

  @Test
  void aQuoteOfAnythingElseIsNotRelayed() {
    when(chats.findByForwardWamid(BOT_ID, "wamid.OTHER")).thenReturn(Optional.empty());

    assertThat(service.relayOwnerReply(bot, "wamid.OTHER", "hello agent", NOW)).isFalse();
    verify(chats, never()).append(any());
  }

  @Test
  void aRepositoryFailureFallsBackToTheAgentInsteadOfThrowing() {
    when(chats.findByForwardWamid(BOT_ID, "wamid.F1")).thenThrow(new RuntimeException("db"));

    assertThat(service.relayOwnerReply(bot, "wamid.F1", "hi", NOW)).isFalse();
  }

  // ── flush ───────────────────────────────────────────────────────────────────

  @Test
  void flushSendsFreshHeldForwardsExpiresStaleOnesAndClearsTheAlert() {
    Conversation thread = ownerThread(Duration.ofHours(30).toSeconds());
    session(null, null, NOW.minusSeconds(600));
    WebChatMessage stale = new WebChatMessage(5L, SESSION_ID, BOT_ID,
        WebChatMessage.Direction.VISITOR, "old", WebChatMessage.ForwardState.HELD, null,
        NOW.minus(Duration.ofHours(25)));
    WebChatMessage fresh = new WebChatMessage(7L, SESSION_ID, BOT_ID,
        WebChatMessage.Direction.VISITOR, "new", WebChatMessage.ForwardState.HELD, null,
        NOW.minusSeconds(600));
    when(chats.findHeld(BOT_ID)).thenReturn(List.of(stale, fresh));
    when(whatsapp.sendText(any(), any(), anyString())).thenReturn("wamid.F7");

    thread.appendAssistantMessage(MessageId.of("prior"), "answer", NOW.minusSeconds(30));
    service.flushHeld(bot, thread, NOW);

    verify(chats).markExpired(5L);
    verify(chats, never()).claimForSend(5L);
    verify(chats).markSent(7L, "wamid.F7");
    thread.appendUserMessage(MessageId.of("question"), "question", NOW);
    assertThat(BurstTail.split(thread.messages()).text()).isEqualTo("question");
    ArgumentCaptor<WebChatSession> saved = ArgumentCaptor.forClass(WebChatSession.class);
    verify(chats).saveSession(saved.capture());
    assertThat(saved.getValue().alertedAt()).isNull();
  }

  @Test
  void flushWithNothingHeldTouchesNothing() {
    Conversation thread = ownerThread(60);
    when(chats.findHeld(BOT_ID)).thenReturn(List.of());

    service.flushHeld(bot, thread, NOW);

    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(chats, never()).saveSession(any());
  }

  @Test void managerForwardsVisitorWithoutAssistantNumber() {
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Shop", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, NOW);
    service = new WebChatRelayService(chats, bots, conversations, delivery, templates, ids, clock);
    session("Ana", null, null);
    when(whatsapp.sendText(eq("manager"), eq(OWNER_JID), anyString())).thenReturn("forward");
    assertThat(service.post(BOT_ID, SESSION_ID, "Hello").delivery()).isEqualTo(Delivery.SENT);
    verify(whatsapp).sendText(eq("manager"), eq(OWNER_JID),
        org.mockito.ArgumentMatchers.startsWith("*Shop*\n"));
    verify(chats).markSent(7L, "forward");
  }
}
