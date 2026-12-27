package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.service.support.ManagerNumber;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.entity.OwnerConversationEvent.Kind;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OwnerConversationAlertsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private OwnerConversationEventRepository events;
  @Mock private IdGenerator ids;

  private OwnerConversationAlertsService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new OwnerConversationAlertsService(events, ids, OwnerFixtures.lines(null));
    bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "p", NOW.minusSeconds(86400));
    bot.linkAdminPhone("34600111222", NOW.minusSeconds(3600));
  }

  private static Conversation conversation() {
    return Conversation.start(ConversationId.of("c-1"), BOT_ID,
        WhatsappJid.of("34600999888@s.whatsapp.net"), NOW.minusSeconds(60));
  }

  /** A thread whose current burst is one customer message at burstAt, answered a second later. */
  private static Conversation withBurstAt(Conversation c, Instant burstAt) {
    c.appendUserMessage(MessageId.of("u-now"), "A que hora abris?", burstAt);
    c.appendAssistantMessage(MessageId.of("a-now"), "Abrimos a las 9.", burstAt.plusSeconds(1));
    return c;
  }

  @Test
  void firstEverInboundIsANewCustomerEvent() {
    when(ids.newId()).thenReturn("e-1");
    Conversation c = withBurstAt(conversation(), NOW.minusSeconds(1));
    c.updateContactName("Marta", NOW);

    service.recordVisit(bot, c, NOW.minusSeconds(1), "A que hora abris?", NOW);

    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    OwnerConversationEvent e = saved.getValue();
    assertThat(e.id()).isEqualTo("e-1");
    assertThat(e.kind()).isEqualTo(Kind.NEW_CUSTOMER);
    assertThat(e.contactLabel()).isEqualTo("Marta");
    assertThat(e.snippet()).isEqualTo("A que hora abris?");
    assertThat(e.previousVisitAt()).isNull();
    assertThat(e.orderCount()).isZero();
    assertThat(e.occurredAt()).isEqualTo(NOW);
  }

  @Test
  void inboundAfterAnHourOfSilenceIsAReturningVisitWithThePreviousVisitStamped() {
    when(ids.newId()).thenReturn("e-1");
    Conversation c = conversation();
    Instant lastWeek = NOW.minusSeconds(7L * 86400);
    c.appendUserMessage(MessageId.of("u-old"), "hola", lastWeek);
    c.appendAssistantMessage(MessageId.of("a-old"), "hola!", lastWeek.plusSeconds(1));
    c.recordCompletedOrder(lastWeek.plusSeconds(2));
    withBurstAt(c, NOW.minusSeconds(1));

    service.recordVisit(bot, c, NOW.minusSeconds(1), "A que hora abris?", NOW);

    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().kind()).isEqualTo(Kind.RETURNING);
    assertThat(saved.getValue().previousVisitAt()).isEqualTo(lastWeek);
    assertThat(saved.getValue().orderCount()).isEqualTo(1);
  }

  @Test
  void inboundTwentyMinutesAfterThePreviousOneIsTheSameVisitAndWritesNothing() {
    Conversation c = conversation();
    c.appendUserMessage(MessageId.of("u-1"), "hola", NOW.minusSeconds(1200));
    c.appendAssistantMessage(MessageId.of("a-1"), "hola!", NOW.minusSeconds(1199));
    withBurstAt(c, NOW.minusSeconds(1));

    service.recordVisit(bot, c, NOW.minusSeconds(1), "A que hora abris?", NOW);

    verify(events, never()).save(any());
  }

  @Test
  void aMultiMessageBurstLooksPastItsOwnMessagesForThePreviousVisit() {
    when(ids.newId()).thenReturn("e-1");
    Conversation c = conversation();
    Instant yesterday = NOW.minusSeconds(86400);
    c.appendUserMessage(MessageId.of("u-old"), "hola", yesterday);
    c.appendAssistantMessage(MessageId.of("a-old"), "hola!", yesterday.plusSeconds(1));
    c.appendUserMessage(MessageId.of("u-b1"), "hola", NOW.minusSeconds(5));
    c.appendUserMessage(MessageId.of("u-b2"), "abris?", NOW.minusSeconds(2));
    c.appendAssistantMessage(MessageId.of("a-now"), "si", NOW);

    service.recordVisit(bot, c, NOW.minusSeconds(2), "hola\nabris?", NOW);

    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().kind()).isEqualTo(Kind.RETURNING);
    assertThat(saved.getValue().previousVisitAt()).isEqualTo(yesterday);
    assertThat(saved.getValue().snippet()).isEqualTo("hola abris?");
  }

  @Test
  void nothingIsWrittenWhenAlertsAreOffOrNoAdminPhoneIsLinked() {
    Conversation c = withBurstAt(conversation(), NOW.minusSeconds(1));
    bot.configureOwnerAlerts(false, OwnerAlertScope.ALL, NOW);
    service.recordVisit(bot, c, NOW.minusSeconds(1), "hola", NOW);
    service.recordHandoff(bot, c, "quiere una persona", NOW);

    Bot unlinked = Bot.create(BotId.of("b-2"), UserId.of("u-1"), "X", "p", NOW);
    service.recordVisit(unlinked, c, NOW.minusSeconds(1), "hola", NOW);

    verify(events, never()).save(any());
  }

  @Test
  void scopeNewOnlyDropsReturningVisitsButNotHandoffs() {
    when(ids.newId()).thenReturn("e-1");
    bot.configureOwnerAlerts(true, OwnerAlertScope.NEW_ONLY, NOW);
    Conversation c = conversation();
    c.appendUserMessage(MessageId.of("u-old"), "hola", NOW.minusSeconds(86400));
    c.appendAssistantMessage(MessageId.of("a-old"), "hola!", NOW.minusSeconds(86399));
    withBurstAt(c, NOW.minusSeconds(1));

    service.recordVisit(bot, c, NOW.minusSeconds(1), "hola", NOW);
    verify(events, never()).save(any());

    service.recordHandoff(bot, c, "quiere una persona", NOW);
    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().kind()).isEqualTo(Kind.HANDOFF);
    assertThat(saved.getValue().snippet()).isEqualTo("quiere una persona");
  }

  @Test
  void scopeHandoffOnlyDropsEveryVisit() {
    bot.configureOwnerAlerts(true, OwnerAlertScope.HANDOFF_ONLY, NOW);
    service.recordVisit(bot, withBurstAt(conversation(), NOW.minusSeconds(1)),
        NOW.minusSeconds(1), "hola", NOW);
    verify(events, never()).save(any());
  }

  @Test
  void aRepositoryFailureIsSwallowed() {
    when(ids.newId()).thenReturn("e-1");
    doThrow(new RuntimeException("db down")).when(events).save(any());
    service.recordVisit(bot, withBurstAt(conversation(), NOW.minusSeconds(1)),
        NOW.minusSeconds(1), "hola", NOW);
    // no exception escapes
    verify(events).save(any());
  }

  @Test
  void anEmptySnippetFallsBackToAPlaceholder() {
    when(ids.newId()).thenReturn("e-1");
    service.recordVisit(bot, withBurstAt(conversation(), NOW.minusSeconds(1)),
        NOW.minusSeconds(1), "   ", NOW);
    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().snippet()).isEqualTo("(sin texto)");
  }

  /** Spec 2026-09-09 §4: a muted contact's message is an event on its own rule — anchored on
   *  the thread's newest USER message BEFORE this bubble is appended. */
  @Test
  void mutedContactFirstEverMessageWritesAMutedContactEvent() {
    when(ids.newId()).thenReturn("e-m1");
    Conversation c = conversation();
    c.updateContactName("Mamá", NOW);

    service.recordMutedContactMessage(bot, c, "Hola hijo", NOW);

    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().kind()).isEqualTo(Kind.MUTED_CONTACT);
    assertThat(saved.getValue().contactLabel()).isEqualTo("Mamá");
    assertThat(saved.getValue().snippet()).isEqualTo("Hola hijo");
    assertThat(saved.getValue().previousVisitAt()).isNull();
  }

  @Test
  void mutedContactMessageInsideAnHourOfThePreviousOneWritesNothing() {
    Conversation c = conversation();
    c.appendUserMessage(MessageId.of("u-prev"), "primer mensaje", NOW.minusSeconds(600));

    service.recordMutedContactMessage(bot, c, "otro", NOW);

    verify(events, never()).save(any());
  }

  @Test
  void mutedContactMessageAfterAnHourWritesAgainWithThePreviousInstant() {
    when(ids.newId()).thenReturn("e-m2");
    Conversation c = conversation();
    c.appendUserMessage(MessageId.of("u-prev"), "primer mensaje", NOW.minusSeconds(3601));

    service.recordMutedContactMessage(bot, c, "otro", NOW);

    ArgumentCaptor<OwnerConversationEvent> saved =
        ArgumentCaptor.forClass(OwnerConversationEvent.class);
    verify(events).save(saved.capture());
    assertThat(saved.getValue().previousVisitAt()).isEqualTo(NOW.minusSeconds(3601));
  }

  @Test
  void mutedContactMessageRespectsTheScopeGates() {
    Conversation c = conversation();
    c.appendUserMessage(MessageId.of("u-prev"), "primer mensaje", NOW.minusSeconds(7200));

    bot.setOwnerAlerts(true, OwnerAlertScope.HANDOFF_ONLY);
    service.recordMutedContactMessage(bot, c, "otro", NOW);
    verify(events, never()).save(any());

    bot.setOwnerAlerts(true, OwnerAlertScope.NEW_ONLY);
    service.recordMutedContactMessage(bot, c, "otro", NOW); // not first-ever → nothing
    verify(events, never()).save(any());

    bot.setOwnerAlerts(false, OwnerAlertScope.ALL);
    service.recordMutedContactMessage(bot, conversation(), "hola", NOW);
    verify(events, never()).save(any());
  }

  @Test
  void mutedContactMessageSwallowsRepositoryFailures() {
    when(ids.newId()).thenReturn("e-m3");
    doThrow(new RuntimeException("db down")).when(events).save(any());

    service.recordMutedContactMessage(bot, conversation(), "hola", NOW); // must not throw
  }

  @Test void managerOnlyAccountRecordsHandoffsEvenWithoutAnAssistantNumber() {
    bot.unlinkAdminPhone(NOW);
    var links = org.mockito.Mockito.mock(com.expressai.application.port.out.ManagerLinks.class);
    var number = new ManagerNumber("meta", "34999", "");
    var lines = new com.expressai.application.service.support.OwnerLines(
        links, number, null, null, () -> NOW, ids);
    when(links.byUser(bot.ownerId())).thenReturn(java.util.Optional.of(
        new com.expressai.application.port.out.ManagerLinks.Link(bot.ownerId(), "34555", NOW, NOW, null)));
    when(ids.newId()).thenReturn("e");
    new OwnerConversationAlertsService(events, ids, lines)
        .recordHandoff(bot, conversation(), "help", NOW);
    verify(events).save(any());
  }
}
