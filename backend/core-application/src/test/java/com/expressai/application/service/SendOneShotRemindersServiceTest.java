package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.application.port.out.WhatsappTemplateGateway;
import com.expressai.application.port.out.WhatsappTemplateGateway.TemplateSummary;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.exception.WhatsappSendException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.OneShotReminderId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendOneShotRemindersServiceTest {

  // 2026-06-16T06:00Z is a Tuesday — "feijoada day" in the base menu.
  private static final Instant NOW = Instant.parse("2026-06-16T06:00:00Z");
  private static final Instant EARLIER = NOW.minusSeconds(100_000);
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("c1");
  private static final WhatsappJid JID = WhatsappJid.of("34600000091@s.whatsapp.net");
  private static final String DISH = "Feijoada Leve";
  private static final String QUOTED_NOTE = "Call \"Dr. Vega\"\nabout the lab";

  @Mock private OneShotReminderRepository reminders;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private WhatsappTemplateGateway templates;
  @Mock private Handler handler;
  @Mock private AiGateway ai;
  @Mock private Clock clock;
  @Mock private IdGenerator ids;

  private SendOneShotRemindersService service;

  @BeforeEach
  void setUp() {
    service = new SendOneShotRemindersService(
        reminders, conversations, bots, whatsapp, templates, ai, clock, ids, OwnerFixtures.delivery(conversations, whatsapp, ids));
    org.mockito.Mockito.lenient().when(clock.now()).thenReturn(NOW);
  }

  private Bot botWithFeijoadaOn(DayOfWeek day) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Personality", EARLIER);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", EARLIER);
    bot.configureDailyReminder(true, "UTC", "say hi", EARLIER);
    Map<DayOfWeek, String> weekly = new EnumMap<>(DayOfWeek.class);
    weekly.put(DayOfWeek.MONDAY, "Strogonoff de Pollo");
    if (day != null) {
      weekly.put(day, DISH);
    }
    bot.setDailyReminderValues(weekly, Map.of(), EARLIER);
    return bot;
  }

  private OneShotReminder dishReminder(Instant fireAt, String menuDish) {
    return OneShotReminder.create(
        OneShotReminderId.of("r1"), CONV_ID, fireAt, "Recordar feijoada", menuDish, EARLIER);
  }

  private void prime(Bot bot, OneShotReminder reminder) {
    when(reminders.findDue(NOW)).thenReturn(List.of(reminder));
    when(conversations.findById(CONV_ID)).thenReturn(
        Optional.of(Conversation.start(CONV_ID, BOT_ID, JID, EARLIER)));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(ids.newId()).thenReturn("m1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(reminders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(ai.processMessage(any())).thenReturn(new AiResult("¡Hoy hay feijoada!", List.of()));
    lenient().when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.x");
  }

  @Test
  void firesWhenTheDishIsStillServedOnTheReminderDay() {
    // Tuesday reminder, menu still serves feijoada on Tuesday → fire normally.
    prime(botWithFeijoadaOn(DayOfWeek.TUESDAY), dishReminder(NOW, DISH));

    service.run();

    verify(ai).processMessage(any());
    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("¡Hoy hay feijoada!"));
    verify(reminders, never()).delete(any());
  }

  @Test
  void reschedulesToTheNewDayWhenTheDishMovedAfterScheduling() {
    // Reminder was set for Tuesday, but the owner moved feijoada to Wednesday. It must follow the
    // dish to Wed 2026-06-17 and NOT fire today.
    prime(botWithFeijoadaOn(DayOfWeek.WEDNESDAY), dishReminder(NOW, DISH));

    service.run();

    ArgumentCaptor<OneShotReminder> saved = ArgumentCaptor.forClass(OneShotReminder.class);
    verify(reminders).save(saved.capture());
    assertThat(saved.getValue().fireAt()).isEqualTo(Instant.parse("2026-06-17T06:00:00Z"));
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(ai, never()).processMessage(any());
    verify(reminders, never()).delete(any());
  }

  @Test
  void cancelsWhenTheDishIsNoLongerOnTheMenu() {
    // Menu no longer serves feijoada on any day → delete the reminder, send nothing.
    prime(botWithFeijoadaOn(null), dishReminder(NOW, DISH));

    service.run();

    verify(reminders).delete(OneShotReminderId.of("r1"));
    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(ai, never()).processMessage(any());
  }

  @Test
  void firesNonDishReminderUnconditionally() {
    // A plain time-based reminder (no menuDish) is never revalidated against the menu.
    prime(botWithWaba(), dishReminder(NOW, null));

    service.run();

    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("¡Hoy hay feijoada!"));
    verify(reminders, never()).delete(any());
    verifyNoInteractions(templates);
  }

  private Bot botWithWaba() {
    Bot bot = botWithFeijoadaOn(null);
    bot.setWhatsappBusinessAccountId("waba-1", EARLIER);
    return bot;
  }

  private OneShotReminder ownerReminder(Instant fireAt, String menuDish) {
    return OneShotReminder.create(OneShotReminderId.of("r1"), CONV_ID, fireAt,
        "Recordar feijoada", menuDish, EARLIER, true);
  }

  private Conversation primeOwner(Bot bot, Instant lastInbound, OneShotReminder... due) {
    bot.linkAdminPhone("34600000091", EARLIER);
    Conversation thread = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    thread.markOwnerAdmin();
    thread.appendUserMessage(MessageId.of("in"), "hola", lastInbound);
    when(reminders.findDue(NOW)).thenAnswer(inv ->
        List.of(due).stream().filter(r -> !r.isFired()).toList());
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    lenient().when(ids.newId()).thenReturn("m1", "m2");
    return thread;
  }

  private TemplateSummary template(String status, String language) {
    return new TemplateSummary("t1", "owner_reminder", status, "UTILITY", language,
        0, 1, null, List.of(), -1, null, null, List.of(), null);
  }

  /** The customer reminder automation (dailyReminderEnabled) gates CUSTOMER reminders. The
   *  owner's own reminder was scheduled with that gate waived (ScheduleReminderService), so the
   *  firing side must waive it too — otherwise the row is stored, skipped every tick and never
   *  arrives (prod, 2026-09-02: the ExpressAi bot has the automation off). */
  @Test
  void insideWindowSendsVerbatimEvenWithCustomerAutomationOff() {
    Bot bot = botWithWaba();
    bot.configureDailyReminder(false, "UTC", null, EARLIER);
    OneShotReminder reminder = ownerReminder(NOW, null);
    primeOwner(bot, NOW.minusSeconds(60), reminder);

    assertThat(service.run().messagesSent()).isEqualTo(1);

    verify(whatsapp).sendText("PNID_1", JID, "⏰ Recordar feijoada");
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verifyNoInteractions(ai, templates);
    assertThat(reminder.firedAt()).contains(NOW);
  }

  /** An owner's reminder goes out word for word, without a model call. Two reasons, and both
   *  matter: bot.personality() is the CUSTOMER persona, which must never appear in an owner
   *  thread (spec 2026-08-29-owner-admin-agent), and an owner who wrote a note wants the note —
   *  not a rewrite of it. */
  @Test
  void outsideWindowUsesApprovedOwnerLanguageAndSanitizesOnlyTheTemplateParameter() {
    Bot bot = botWithWaba();
    bot.setLanguage("en", EARLIER);
    String note = "Call\n\tAna     about " + "x".repeat(300);
    OneShotReminder reminder = OneShotReminder.create(
        OneShotReminderId.of("r1"), CONV_ID, NOW, note, null, EARLIER, true);
    Conversation thread = primeOwner(bot, EARLIER, reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of(template("APPROVED", "en")));
    when(whatsapp.sendTemplate(any(), any(), any())).thenAnswer(inv -> {
      assertThat(reminder.isFired()).isTrue();
      verify(reminders).save(reminder);
      return "wamid.owner";
    });

    assertThat(service.run().messagesSent()).isEqualTo(1);

    ArgumentCaptor<TemplateMessage> sent = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), sent.capture());
    assertThat(sent.getValue().name()).isEqualTo("owner_reminder");
    assertThat(sent.getValue().languageCode()).isEqualTo("en");
    assertThat(sent.getValue().headerParams()).isEmpty();
    assertThat(sent.getValue().bodyParams()).containsExactly("Call Ana about " + "x".repeat(145));
    verify(whatsapp, never()).sendText(any(), any(), any());
    verifyNoInteractions(ai);
    verify(conversations).saveOwnerPost(thread);
    assertThat(thread.messages().get(1).content()).isEqualTo("⏰ " + note);
    verify(conversations).attachWabaMessageId(MessageId.of("m1"), "wamid.owner");
  }

  private void assertHeld(Bot bot) {
    OneShotReminder reminder = ownerReminder(NOW, null);
    Conversation thread = primeOwner(bot, EARLIER, reminder);

    assertThat(service.run().messagesSent()).isZero();

    assertThat(reminder.isFired()).isFalse();
    assertThat(thread.messages()).hasSize(1);
    verify(conversations, never()).save(any());
    verify(reminders, never()).save(any());
    verifyNoInteractions(whatsapp, ai);
  }

  @Test
  void holdsWhenOnlyAnotherTemplateIsApproved() {
    when(templates.listTemplates("waba-1")).thenReturn(List.of(
        template("PENDING", "es"),
        new TemplateSummary("t2", "owner_activity_alert", "APPROVED", "UTILITY", "es")));
    assertHeld(botWithWaba());
  }

  @Test
  void holdsWhenOnlyTheWrongLanguageIsApproved() {
    when(templates.listTemplates("waba-1")).thenReturn(List.of(template("APPROVED", "en")));
    assertHeld(botWithWaba());
  }

  @Test
  void holdsWithoutAWabaIdAndSkipsLookup() {
    assertHeld(botWithFeijoadaOn(null));
    verifyNoInteractions(templates);
  }

  @Test
  void lookupFailureHoldsBothRemindersButDoesNotBlockAnotherBot() {
    OneShotReminder first = ownerReminder(NOW.minusSeconds(120), null);
    OneShotReminder second = OneShotReminder.create(
        OneShotReminderId.of("r2"), CONV_ID, NOW.minusSeconds(60), "second", null, EARLIER, true);
    Bot other = Bot.create(BotId.of("bot-2"), OWNER, "Ben", "Personality", EARLIER);
    other.attachWhatsappPhoneNumber("PNID_2", "+34999999998", EARLIER);
    other.linkAdminPhone("34600000091", EARLIER);
    other.setWhatsappBusinessAccountId("waba-2", EARLIER);
    Conversation thread = Conversation.start(ConversationId.of("c2"), other.id(), JID, EARLIER);
    thread.markOwnerAdmin();
    OneShotReminder third = OneShotReminder.create(
        OneShotReminderId.of("r3"), thread.id(), NOW, "third", null, EARLIER, true);
    Conversation held = primeOwner(botWithWaba(), EARLIER, first, second, third);
    when(conversations.findById(thread.id())).thenReturn(Optional.of(thread));
    when(bots.findById(other.id())).thenReturn(Optional.of(other));
    when(templates.listTemplates("waba-1")).thenThrow(new RuntimeException("offline"));
    when(templates.listTemplates("waba-2")).thenReturn(List.of(template("APPROVED", "es")));

    assertThat(service.run().messagesSent()).isEqualTo(1);

    verify(templates).listTemplates("waba-1");
    assertThat(first.isFired()).isFalse();
    assertThat(second.isFired()).isFalse();
    verify(conversations, never()).save(held);
    verify(whatsapp).sendTemplate("PNID_2", JID,
        new TemplateMessage("owner_reminder", "es", List.of(), List.of("third")));
  }

  @Test
  void heldReminderGoesOutFreeFormOnFirstTickAfterOwnerWrites() {
    OneShotReminder reminder = ownerReminder(NOW, null);
    Conversation thread = primeOwner(botWithWaba(), EARLIER, reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of());

    assertThat(service.run().messagesSent()).isZero();
    verifyNoInteractions(whatsapp);
    assertThat(reminder.isFired()).isFalse();

    Instant next = NOW.plusSeconds(60);
    thread.appendUserMessage(MessageId.of("new"), "hola", NOW.plusSeconds(30));
    when(clock.now()).thenReturn(next);
    when(reminders.findDue(next)).thenReturn(List.of(reminder));
    assertThat(service.run().messagesSent()).isEqualTo(1);
    verify(templates).listTemplates("waba-1");
    verify(whatsapp).sendText("PNID_1", JID, "⏰ Recordar feijoada");
    assertThat(reminder.firedAt()).contains(next);
  }

  @Test
  void looksUpOncePerBotAndRechecksApprovalOnTheNextRun() {
    OneShotReminder first = ownerReminder(NOW, null);
    OneShotReminder second = OneShotReminder.create(
        OneShotReminderId.of("r2"), CONV_ID, NOW, "second", null, EARLIER, true);
    primeOwner(botWithWaba(), EARLIER, first, second);
    when(templates.listTemplates("waba-1")).thenReturn(List.of())
        .thenReturn(List.of(template("APPROVED", "es")));

    assertThat(service.run().messagesSent()).isZero();
    assertThat(service.run().messagesSent()).isEqualTo(2);
    verify(templates, times(2)).listTemplates("waba-1");
    verify(whatsapp, times(2)).sendTemplate(eq("PNID_1"), eq(JID), any());
  }

  @Test
  void aBotLoadFailureOnOneReminderDoesNotStopTheNext() {
    OneShotReminder first = ownerReminder(NOW.minusSeconds(60), null);
    OneShotReminder second = OneShotReminder.create(
        OneShotReminderId.of("r2"), ConversationId.of("c2"), NOW, "second", null, EARLIER, true);
    Bot other = Bot.create(BotId.of("bot-2"), OWNER, "Ben", "Personality", EARLIER);
    other.attachWhatsappPhoneNumber("PNID_2", "+34999999998", EARLIER);
    other.linkAdminPhone("34600000091", EARLIER);
    Conversation thread = Conversation.start(ConversationId.of("c2"), other.id(), JID, EARLIER);
    thread.markOwnerAdmin();
    thread.appendUserMessage(MessageId.of("in"), "hola", NOW.minusSeconds(60));
    when(reminders.findDue(NOW)).thenReturn(List.of(first, second));
    when(conversations.findById(CONV_ID)).thenReturn(
        Optional.of(Conversation.start(CONV_ID, BOT_ID, JID, EARLIER)));
    when(conversations.findById(thread.id())).thenReturn(Optional.of(thread));
    when(bots.findById(BOT_ID)).thenThrow(new IllegalStateException("db down"));
    when(bots.findById(other.id())).thenReturn(Optional.of(other));
    lenient().when(ids.newId()).thenReturn("m1");

    String warning = captureWarning(service::run);

    assertThat(first.isFired()).isFalse();
    assertThat(second.isFired()).isTrue();
    verify(whatsapp).sendText("PNID_2", JID, "⏰ second");
    assertThat(warning).contains("r1", "IllegalStateException", "at=").doesNotContain("db down");
  }

  @Test
  void exactly24HoursAfterTheLastOwnerMessageStillSendsFreeForm() {
    OneShotReminder reminder = ownerReminder(NOW, null);
    Conversation thread = primeOwner(botWithWaba(), NOW.minus(Duration.ofHours(24)), reminder);

    assertThat(thread.withinServiceWindow(NOW)).isTrue();
    assertThat(service.run().messagesSent()).isEqualTo(1);

    verify(whatsapp).sendText("PNID_1", JID, "⏰ Recordar feijoada");
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verifyNoInteractions(templates);
  }

  @Test
  void oneSecondPast24HoursAfterTheLastOwnerMessageUsesTheTemplate() {
    OneShotReminder reminder = ownerReminder(NOW, null);
    Conversation thread = primeOwner(
        botWithWaba(), NOW.minus(Duration.ofHours(24)).minusSeconds(1), reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of(template("APPROVED", "es")));

    assertThat(thread.withinServiceWindow(NOW)).isFalse();
    assertThat(service.run().messagesSent()).isEqualTo(1);

    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), any());
    verify(whatsapp, never()).sendText(any(), any(), any());
  }

  @Test
  void aFreeFormOwnerSendFailureMarksTheMessageFailedAndIsNotResent() {
    OneShotReminder reminder = ownerReminder(NOW, null);
    primeOwner(botWithWaba(), NOW.minusSeconds(60), reminder);
    when(whatsapp.sendText(any(), any(), any())).thenThrow(new RuntimeException("rejected"));

    assertThat(service.run().messagesSent()).isZero();
    assertThat(service.run().messagesSent()).isZero();

    assertThat(reminder.isFired()).isTrue();
    verify(whatsapp).sendText(any(), any(), any());
    verify(conversations).markMessageFailed(eq(MessageId.of("m1")), any());
  }

  private static String jsonEscaped(String text) {
    return text.replace("\"", "\\\"").replace("\n", "\\n");
  }

  private void assertSendFailureLeaksNoNote(RuntimeException failure, String expectedReason) {
    OneShotReminder reminder = OneShotReminder.create(
        OneShotReminderId.of("r1"), CONV_ID, NOW, QUOTED_NOTE, null, EARLIER, true);
    primeOwner(botWithWaba(), EARLIER, reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of(template("APPROVED", "es")));
    when(whatsapp.sendTemplate(any(), any(), any())).thenThrow(failure);

    String warning = captureWarning(service::run);

    ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
    verify(conversations).markMessageFailed(eq(MessageId.of("m1")), stored.capture());
    assertThat(stored.getValue()).isEqualTo(expectedReason);
    assertThat(warning).contains("r1", "bot-1", "error=" + expectedReason)
        .doesNotContain(QUOTED_NOTE, jsonEscaped(QUOTED_NOTE), "Vega");
    assertThat(stored.getValue()).doesNotContain(QUOTED_NOTE, jsonEscaped(QUOTED_NOTE), "Vega");
  }

  @Test
  void aFailureEchoingTheEscapedNoteLogsAndStoresOnlyTheMetaCode() {
    assertSendFailureLeaksNoNote(
        new RuntimeException("{\"error\":{\"message\":\"Param " + jsonEscaped(QUOTED_NOTE)
            + "\",\"type\":\"OAuthException\",\"code\": 131026}}"),
        "RuntimeException code=131026");
  }

  @Test
  void aWhatsappSendExceptionLogsAndStoresOnlyItsStatusAndCode() {
    assertSendFailureLeaksNoNote(
        new WhatsappSendException(400, 131026, "echo " + jsonEscaped(QUOTED_NOTE), null),
        "WhatsappSendException status=400 code=131026");
  }

  @Test
  void failedSendWarnsWithoutLeakingTextAndIsNotRetried() {
    OneShotReminder reminder = ownerReminder(NOW, null);
    primeOwner(botWithWaba(), EARLIER, reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of(template("APPROVED", "es")));
    when(whatsapp.sendTemplate(any(), any(), any())).thenThrow(
        new RuntimeException("rejected " + reminder.instruction() + "x".repeat(1000)));
    String warning = captureWarning(() -> {
      assertThat(service.run().messagesSent()).isZero();
      assertThat(service.run().messagesSent()).isZero();
    });

    assertThat(reminder.isFired()).isTrue();
    verify(reminders).save(reminder);
    verify(whatsapp).sendTemplate(any(), any(), any());
    verify(conversations).markMessageFailed(eq(MessageId.of("m1")), any());
    assertThat(warning).contains("r1", "bot-1", "RuntimeException")
        .doesNotContain(reminder.instruction(), "rejected").hasSizeLessThan(400);
  }

  @Test
  void customerSendFailureAlsoWarnsWithoutLoggingTheReplyOrInstruction() {
    OneShotReminder reminder = dishReminder(NOW, null);
    prime(botWithFeijoadaOn(null), reminder);
    when(whatsapp.sendText(any(), any(), any())).thenThrow(
        new RuntimeException("rejected ¡Hoy hay feijoada! " + reminder.instruction()));

    String warning = captureWarning(service::run);

    assertThat(warning).contains("r1", "bot-1", "RuntimeException")
        .doesNotContain("¡Hoy hay feijoada!", reminder.instruction(), "rejected");
    verify(conversations).markMessageFailed(eq(MessageId.of("m1")), any());
    verifyNoInteractions(templates);
  }

  @Test
  void aContinuousHoldLogsOnlyOnceAcrossTicks() {
    primeOwner(botWithWaba(), EARLIER, ownerReminder(NOW, null));
    when(templates.listTemplates("waba-1")).thenThrow(new RuntimeException("offline"));

    String warning = captureWarning(() -> {
      service.run();
      service.run();
    });

    assertThat(warning).contains("bot-1", "r1", "lookup failed")
        .doesNotContain("Recordar feijoada");
    verify(templates, times(2)).listTemplates("waba-1");
    verifyNoInteractions(whatsapp);
  }

  @Test
  void aHoldIsLoggedOncePerReasonAndAgainWhenTheReasonChanges() {
    primeOwner(botWithWaba(), EARLIER, ownerReminder(NOW, null));
    RuntimeException offline = new RuntimeException("offline");
    when(templates.listTemplates("waba-1")).thenThrow(offline).thenThrow(offline)
        .thenReturn(List.of());

    List<String> warnings = captureWarnings(() -> {
      service.run();
      service.run();
      service.run();
      service.run();
    });

    assertThat(warnings).hasSize(2);
    assertThat(warnings.get(0)).contains("bot-1", "r1", "lookup failed");
    assertThat(warnings.get(1)).contains("bot-1", "r1", "no approved owner_reminder in es");
    verify(templates, times(4)).listTemplates("waba-1");
    verifyNoInteractions(whatsapp);
  }

  private String captureWarning(Runnable action) {
    List<String> warnings = captureWarnings(action);
    assertThat(warnings).hasSize(1);
    return warnings.get(0);
  }

  private List<String> captureWarnings(Runnable action) {
    Logger logger = Logger.getLogger(SendOneShotRemindersService.class.getName());
    Level original = logger.getLevel();
    logger.setLevel(Level.WARNING);
    logger.addHandler(handler);
    try {
      action.run();
    } finally {
      logger.removeHandler(handler);
      logger.setLevel(original);
    }
    ArgumentCaptor<LogRecord> warning = ArgumentCaptor.forClass(LogRecord.class);
    verify(handler, atLeastOnce()).publish(warning.capture());
    assertThat(warning.getAllValues()).allSatisfy(record -> {
      assertThat(record.getLevel()).isEqualTo(Level.WARNING);
      assertThat(record.getThrown()).isNull();
    });
    return warning.getAllValues().stream().map(LogRecord::getMessage).toList();
  }

  /** The customer gate still holds for customer threads. */
  @Test
  void aCustomerReminderIsStillSkippedWhenTheAutomationIsOff() {
    Bot bot = botWithFeijoadaOn(null);
    bot.configureDailyReminder(false, "UTC", null, EARLIER);
    prime(bot, dishReminder(NOW, null));

    service.run();

    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(ai, never()).processMessage(any());
  }

  @Test
  void anOwnerReminderOnTheDashboardThreadNeedsNoNumber() {
    Bot numberless = Bot.create(BOT_ID, OWNER, "Ana", "Personality", EARLIER);
    Conversation dashboard = Conversation.startDashboard(
        CONV_ID, BOT_ID, WhatsappJid.ofDashboard(BOT_ID.value()), EARLIER);
    when(reminders.findDue(NOW)).thenReturn(List.of(ownerReminder(NOW, null)));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(dashboard));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(numberless));
    when(ids.newId()).thenReturn("m1");

    var result = service.run();

    org.assertj.core.api.Assertions.assertThat(result.messagesSent()).isEqualTo(1);
    org.assertj.core.api.Assertions.assertThat(dashboard.messages())
        .extracting(m -> m.content()).containsExactly("⏰ Recordar feijoada");
    org.assertj.core.api.Assertions.assertThat(dashboard.messages().get(0).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.PROACTIVE);
    verifyNoInteractions(whatsapp, ai, templates);
  }

  @Test void managerHoldsUntilTemplateHasTheAdditionalNameParameter() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "p", EARLIER);
    var delivery = OwnerFixtures.manager(bot, conversations, bots, whatsapp, ids, clock, EARLIER);
    service = new SendOneShotRemindersService(
        reminders, conversations, bots, whatsapp, templates, ai, clock, ids, delivery);
    OneShotReminder reminder = ownerReminder(NOW, null);
    Conversation thread = OwnerFixtures.managerThread(bot, CONV_ID, EARLIER);
    thread.appendUserMessage(MessageId.of("in"), "recent on thread only", NOW);
    when(reminders.findDue(NOW)).thenReturn(List.of(reminder));
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(thread));
    when(ids.newId()).thenReturn("out");
    when(templates.listTemplates("manager-waba")).thenReturn(List.of(template("APPROVED", "es")))
        .thenReturn(List.of(new TemplateSummary("t1", "owner_reminder", "APPROVED", "UTILITY",
            "es", 0, 2, null, List.of(), -1, null, null, List.of(), null)));
    assertThat(service.run().messagesSent()).isZero();
    assertThat(reminder.isFired()).isFalse();
    assertThat(service.run().messagesSent()).isOne();
    ArgumentCaptor<TemplateMessage> sent = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("manager"), eq(OwnerFixtures.OWNER), sent.capture());
    assertThat(sent.getValue().bodyParams()).containsExactly("Ana", "Recordar feijoada");
    verifyNoInteractions(ai);
  }

  @Test void allOwnerTemplatesRequireTheDestinationParameterCount() {
    var legacy = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    legacy.markOwnerAdmin();
    var manager = OwnerFixtures.managerThread(botWithWaba(), CONV_ID, EARLIER);
    var counts = java.util.Map.of("owner_web_chat_alert", 0, "owner_reminder", 1,
        "owner_email_reply_alert", 2, "owner_activity_alert", 3);
    counts.forEach((name, count) -> {
      for (int extra = 0; extra <= 1; extra++) {
        var summary = new TemplateSummary("t", name, "APPROVED", "UTILITY", "es", 0,
            count + extra, null, List.of(), -1, null, null, List.of(), null);
        assertThat(OwnerThreadDelivery.fits(legacy, summary, count)).isEqualTo(extra == 0);
        assertThat(OwnerThreadDelivery.fits(manager, summary, count)).isEqualTo(extra == 1);
      }
    });
  }

  @Test void formerAdminCustomerReminderFiresAsCustomerWork() {
    var bot = botWithFeijoadaOn(null);
    var reminder = dishReminder(NOW, null);
    prime(bot, reminder);
    var former = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    former.markOwnerAdmin();
    when(conversations.findById(CONV_ID)).thenReturn(Optional.of(former));
    assertThat(service.run().messagesSent()).isOne();
    verify(ai).processMessage(any());
    assertThat(reminder.isFired()).isTrue();
  }

  @Test void approvedMediaHeaderDoesNotConsumeReminder() {
    var reminder = ownerReminder(NOW, null);
    primeOwner(botWithWaba(), EARLIER, reminder);
    when(templates.listTemplates("waba-1")).thenReturn(List.of(new TemplateSummary("t",
        "owner_reminder", "APPROVED", "UTILITY", "es", 0, 1, null, List.of(), -1,
        null, null, List.of(), "IMAGE")));
    assertThat(service.run().messagesSent()).isZero();
    assertThat(reminder.isFired()).isFalse();
    verifyNoInteractions(whatsapp);
  }
}
