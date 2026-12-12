package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.DailyValueFeedGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.application.port.out.WhatsappGateway.TemplateMessage;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendDailyRemindersServiceTest {

  private static final Instant NOW = Instant.parse("2026-05-31T10:00:00Z");
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final WhatsappJid JID = WhatsappJid.of("34600000091@s.whatsapp.net");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private AiGateway ai;
  @Mock private Clock clock;
  @Mock private IdGenerator ids;
  @Mock private DailyValueFeedGateway feed;
  @Mock private com.expressai.application.port.out.TemplateButtonActionRepository buttonActions;
  @Mock private com.expressai.application.port.out.TemplateHeaderImageRepository headerImages;
  @Mock private com.expressai.application.port.out.BotDocumentStorageGateway storage;
  @Mock private com.expressai.application.port.out.ProcessedMessageStore processedMessages;

  private SendDailyRemindersService service;

  @BeforeEach
  void setUp() {
    service = new SendDailyRemindersService(
        bots, conversations, whatsapp, ai, clock, ids, feed, buttonActions,
        new TemplateHeaderImageMediaUploader(headerImages, storage, whatsapp), processedMessages);
  }

  private Bot reminderBot(boolean withTemplate, boolean withInstruction) {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", NOW.minusSeconds(100000));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", NOW.minusSeconds(100000));
    bot.configureDailyReminder(true, "UTC", withInstruction ? "say hi" : null, NOW.minusSeconds(50000));
    if (withTemplate) {
      bot.setDailyReminderTemplate(
          "daily_reminder", "es_ES",
          List.of(Bot.TEMPLATE_PARAM_CUSTOMER_NAME, "extra"), NOW.minusSeconds(50000));
    }
    return bot;
  }

  /** Opted-in conversation due now (scheduled 09:00, local now 10:00). lastInbound controls the
   *  24h window. */
  private Conversation dueConversation(Instant lastInbound) {
    Conversation convo = Conversation.start(ConversationId.of("c1"), BOT_ID, JID, NOW.minusSeconds(90000));
    if (lastInbound != null) {
      convo.appendUserMessage(MessageId.of("u1"), "hola", lastInbound);
    }
    convo.optIntoDailyReminder(9, 0, NOW.minusSeconds(40000));
    return convo;
  }

  private void prime(Bot bot, Conversation convo) {
    when(clock.now()).thenReturn(NOW);
    when(bots.findAllWithDailyReminderEnabled()).thenReturn(List.of(bot));
    when(conversations.findOptedInForDailyReminder(BOT_ID)).thenReturn(List.of(convo));
    // Not exercised on the skip path — keep lenient so strict stubbing doesn't fail that test.
    org.mockito.Mockito.lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    org.mockito.Mockito.lenient().when(ids.newId()).thenReturn("m1");
  }

  @Test
  void templateConfigured_sendsTemplateResolvingCustomerName_regardlessOfWindow() {
    Bot bot = reminderBot(true, false); // template, no instruction — must still run
    Conversation convo = dueConversation(null); // no inbound → outside window
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    var result = service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    TemplateMessage sent = captor.getValue();
    assertThat(sent.name()).isEqualTo("daily_reminder");
    assertThat(sent.languageCode()).isEqualTo("es_ES");
    assertThat(sent.bodyParams()).containsExactly("+34600000091", "extra");
    verify(whatsapp, never()).sendText(any(), any(), any());
    assertThat(result.messagesSent()).isEqualTo(1);
    org.assertj.core.api.Assertions.assertThat(convo.messages().get(convo.messages().size() - 1).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.BULK);
  }

  @Test
  void batchPreorderBot_attachesPledgeButtonPayloadsToBroadcast() {
    Bot bot = reminderBot(true, false);
    bot.configureBatchPreorder(true, 10, NOW.minusSeconds(50000));
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    // Tapping these buttons comes back as PLEDGE_1 / PLEDGE_2 so the ingest parser records a pledge.
    assertThat(captor.getValue().quickReplyPayloads()).containsExactly("PLEDGE_1", "PLEDGE_2");
  }

  @Test
  void respectsConfiguredButtonActionsWhenSet() {
    Bot bot = reminderBot(true, false);
    bot.configureBatchPreorder(true, 10, NOW.minusSeconds(50000));
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    // Owner configured: button 0 = pledge 1 ración, button 1 = unsubscribe (NOT a second pledge).
    when(buttonActions.findByBotIdAndTemplateName(BOT_ID, "daily_reminder")).thenReturn(List.of(
        new com.expressai.domain.entity.TemplateButtonAction(
            BOT_ID, "daily_reminder", 0, com.expressai.domain.enums.ButtonActionType.PLEDGE, 1),
        new com.expressai.domain.entity.TemplateButtonAction(
            BOT_ID, "daily_reminder", 1, com.expressai.domain.enums.ButtonActionType.OPT_OUT, null)));
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    // Button 1 stays "unsubscribe" — it is NOT hijacked into a 2-ración pledge.
    assertThat(captor.getValue().quickReplyPayloads()).containsExactly("ACT:PLEDGE:1", "ACT:OPT_OUT");
  }

  @Test
  void nonBatchBot_sendsBroadcastWithoutButtonPayloads() {
    Bot bot = reminderBot(true, false);
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    assertThat(captor.getValue().quickReplyPayloads()).isEmpty();
  }

  private Bot feedBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", NOW.minusSeconds(100000));
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", NOW.minusSeconds(100000));
    bot.configureDailyReminder(true, "UTC", null, NOW.minusSeconds(50000));
    bot.setDailyReminderTemplate("daily_reminder", "es_ES",
        java.util.List.of(Bot.TEMPLATE_PARAM_CUSTOMER_NAME, Bot.TEMPLATE_PARAM_FEED),
        NOW.minusSeconds(50000));
    bot.setDailyReminderFeedUrl("https://feed.test/today", NOW.minusSeconds(50000));
    return bot;
  }

  @Test
  void templateSendFailure_marksMessageFailedWithReason() {
    Bot bot = reminderBot(true, false); // template params [{{name}}, "extra"], no feed
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any()))
        .thenThrow(new RuntimeException("400 Bad Request: number of parameters does not match"));

    service.run();

    verify(whatsapp).sendTemplate(any(), any(), any());
    verify(conversations).markMessageFailed(
        any(), org.mockito.ArgumentMatchers.contains("number of parameters"));
  }

  @Test
  void feedValue_resolvesIntoTemplateParam() {
    Bot bot = feedBot();
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(feed.fetchTodayValue("https://feed.test/today"))
        .thenReturn(java.util.Optional.of("paella"));
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    assertThat(captor.getValue().bodyParams()).containsExactly("+34600000091", "paella");
  }

  @Test
  void weeklyValues_resolveIntoTemplateParam_withoutFetchingFeed() {
    // NOW (2026-05-31 UTC) is a Sunday; the weekly menu supplies that day's value directly.
    Bot bot = feedBot();
    bot.setDailyReminderFeedUrl(null, NOW); // no external feed configured
    bot.setDailyReminderValues(
        java.util.Map.of(java.time.DayOfWeek.SUNDAY, "Strogonoff"), java.util.Map.of(), NOW);
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    assertThat(captor.getValue().bodyParams()).containsExactly("+34600000091", "Strogonoff");
    verify(feed, never()).fetchTodayValue(any());
  }

  @Test
  void menuDateOverride_winsOverWeeklyRotation() {
    Bot bot = feedBot();
    bot.setDailyReminderFeedUrl(null, NOW);
    bot.setDailyReminderValues(
        java.util.Map.of(java.time.DayOfWeek.SUNDAY, "Strogonoff"),
        java.util.Map.of(java.time.LocalDate.parse("2026-05-31"), "Feijoada"),
        NOW);
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    assertThat(captor.getValue().bodyParams()).containsExactly("+34600000091", "Feijoada");
  }

  @Test
  void weeklyValuesMissingTodaysDay_fallsBackToFeedUrl() {
    // Menu only covers Monday; today is Sunday, so the feed URL is the fallback.
    Bot bot = feedBot();
    bot.setDailyReminderValues(
        java.util.Map.of(java.time.DayOfWeek.MONDAY, "Strogonoff"), java.util.Map.of(), NOW);
    Conversation convo = dueConversation(null);
    prime(bot, convo);
    when(feed.fetchTodayValue("https://feed.test/today"))
        .thenReturn(java.util.Optional.of("paella"));
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    assertThat(captor.getValue().bodyParams()).containsExactly("+34600000091", "paella");
  }

  @Test
  void skipsBotsOnVacation() {
    Bot bot = reminderBot(true, false); // template mode, which otherwise bypasses the 24h window
    bot.configureVacationMode(
        true, java.time.LocalDate.of(2026, 5, 1), java.time.LocalDate.of(2026, 6, 30), "UTC",
        null, NOW.minusSeconds(50000));
    when(clock.now()).thenReturn(NOW);
    when(bots.findAllWithDailyReminderEnabled()).thenReturn(List.of(bot));

    var result = service.run();

    assertThat(result.messagesSent()).isEqualTo(0);
    verifyNoInteractions(whatsapp);
    verify(conversations, never()).findOptedInForDailyReminder(any());
  }

  @Test
  void feedEmpty_skipsBotWithoutSending() {
    Bot bot = feedBot();
    when(clock.now()).thenReturn(NOW);
    when(bots.findAllWithDailyReminderEnabled()).thenReturn(List.of(bot));
    when(feed.fetchTodayValue("https://feed.test/today")).thenReturn(java.util.Optional.empty());

    var result = service.run();

    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(conversations, never()).findOptedInForDailyReminder(any());
    assertThat(result.messagesSent()).isEqualTo(0);
  }

  @Test
  void noTemplate_withinWindow_sendsFreeFormAiText() {
    Bot bot = reminderBot(false, true);
    Conversation convo = dueConversation(NOW.minusSeconds(3600)); // inbound 1h ago → within window
    prime(bot, convo);
    when(ai.processMessage(any())).thenReturn(new AiResult("Hi there!", List.of()));
    when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.s");

    service.run();

    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("Hi there!"));
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
  }

  @Test
  void noTemplate_outsideWindow_skipsWithoutSending() {
    Bot bot = reminderBot(false, true);
    Conversation convo = dueConversation(NOW.minusSeconds(25 * 3600)); // inbound 25h ago → outside
    prime(bot, convo);

    var result = service.run();

    verify(whatsapp, never()).sendText(any(), any(), any());
    verify(whatsapp, never()).sendTemplate(any(), any(), any());
    verify(ai, never()).processMessage(any());
    assertThat(result.messagesSent()).isEqualTo(0);
  }

  private static Map<DayOfWeek, DayHours> mondayToFriday() {
    Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
    DayHours window = new DayHours(LocalTime.of(8, 0), LocalTime.of(18, 0));
    for (DayOfWeek d : List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)) {
      schedule.put(d, window);
    }
    return schedule;
  }

  @Test
  void operatingHoursClosedToday_templateStillSends_andResolvesNextDay() {
    // 2026-04-25 is a Saturday; bot open Mon–Fri with a pre-order TEMPLATE (like MiuMarmita). The
    // reminder STILL fires on a closed day; the {{next_day}} param resolves to the next open day.
    Instant saturday = Instant.parse("2026-04-25T10:00:00Z");
    Instant earlier = saturday.minusSeconds(100000);
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", earlier);
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", earlier);
    bot.configureDailyReminder(true, "UTC", null, earlier);
    bot.setDailyReminderTemplate(
        "ana_tpl", "es",
        List.of(Bot.TEMPLATE_PARAM_CUSTOMER_NAME, Bot.TEMPLATE_PARAM_NEXT_DAY), earlier);
    bot.configureBatchPreorder(true, 10, earlier);
    bot.configureOperatingHours(true, "UTC", mondayToFriday(), earlier);

    Conversation convo = Conversation.start(ConversationId.of("c1"), BOT_ID, JID, earlier);
    convo.optIntoDailyReminder(9, 0, earlier); // due at 10:00; template sends regardless of window

    when(clock.now()).thenReturn(saturday);
    when(bots.findAllWithDailyReminderEnabled()).thenReturn(List.of(bot));
    when(conversations.findOptedInForDailyReminder(BOT_ID)).thenReturn(List.of(convo));
    org.mockito.Mockito.lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    org.mockito.Mockito.lenient().when(ids.newId()).thenReturn("m1");
    when(whatsapp.sendTemplate(any(), any(), any())).thenReturn("wamid.t");

    var result = service.run();

    ArgumentCaptor<TemplateMessage> captor = ArgumentCaptor.forClass(TemplateMessage.class);
    verify(whatsapp).sendTemplate(eq("PNID_1"), eq(JID), captor.capture());
    // Saturday → next available open day is Monday 2026-04-27 (bot language es → "lunes").
    assertThat(captor.getValue().bodyParams())
        .containsExactly("+34600000091", "lunes 2026-04-27");
    assertThat(result.messagesSent()).isEqualTo(1);
  }

  @Test
  void operatingHoursPastCutoff_freeFormPromptStatesNextOpenDay() {
    // 2026-04-24 is a Friday (open). Now is 12:00, past the 10:00 cutoff, so the next deliverable
    // day is Saturday → closed → Monday 2026-04-27. Friday is open, so the bot is NOT skipped.
    Instant fridayAfterCutoff = Instant.parse("2026-04-24T12:00:00Z");
    Instant earlier = fridayAfterCutoff.minusSeconds(200000);
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "Personality", earlier); // default language es
    bot.attachWhatsappPhoneNumber("PNID_1", "+34999999999", earlier);
    bot.configureDailyReminder(true, "UTC", "say hi", earlier);
    bot.configureOrderCutoff(true, 10, 0, "UTC", earlier);
    bot.configureOperatingHours(true, "UTC", mondayToFriday(), earlier);

    Conversation convo = Conversation.start(ConversationId.of("c1"), BOT_ID, JID, earlier);
    convo.appendUserMessage(MessageId.of("u1"), "hola", fridayAfterCutoff.minusSeconds(3600));
    convo.optIntoDailyReminder(9, 0, earlier);

    when(clock.now()).thenReturn(fridayAfterCutoff);
    when(bots.findAllWithDailyReminderEnabled()).thenReturn(List.of(bot));
    when(conversations.findOptedInForDailyReminder(BOT_ID)).thenReturn(List.of(convo));
    org.mockito.Mockito.lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    org.mockito.Mockito.lenient().when(ids.newId()).thenReturn("m1");
    when(ai.processMessage(any())).thenReturn(new AiResult("ok", List.of()));
    when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.s");

    service.run();

    ArgumentCaptor<AiRequest> captor = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(captor.capture());
    String prompt = captor.getValue().userMessage();
    assertThat(prompt).contains("2026-04-27");   // Monday, the next open day
    assertThat(prompt).contains("lunes");        // bot language is Spanish
    assertThat(prompt).contains("CERRADO hoy");  // closed-today / past-cutoff rule
  }

  @Test
  void noOperatingHours_freeFormPromptHasNoNextAvailableLine() {
    Bot bot = reminderBot(false, true);
    Conversation convo = dueConversation(NOW.minusSeconds(3600));
    prime(bot, convo);
    when(ai.processMessage(any())).thenReturn(new AiResult("Hi", List.of()));
    when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.s");

    service.run();

    ArgumentCaptor<AiRequest> captor = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(captor.capture());
    assertThat(captor.getValue().userMessage()).doesNotContain("Próximo día disponible");
  }

  /** Bot open Mon–Fri 08:00–18:00 (Sat/Sun closed) in Madrid, with a 10:00 same-day cutoff. */
  private Bot weekdayBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Ana", "Friendly", NOW.minusSeconds(100000));
    Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
    for (DayOfWeek d : List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)) {
      schedule.put(d, new DayHours(LocalTime.of(8, 0), LocalTime.of(18, 0)));
    }
    bot.configureOperatingHours(true, "Europe/Madrid", schedule, NOW.minusSeconds(100000));
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", NOW.minusSeconds(100000));
    return bot;
  }

  @Test
  void serviceDayPhraseSaysTodayOnAnOpenWeekdayBeforeCutoff() {
    Bot bot = weekdayBot();
    // Monday 2026-06-08 09:00 Madrid (CEST, UTC+2) = 07:00 UTC, before the 10:00 cutoff.
    Instant mondayMorning = Instant.parse("2026-06-08T07:00:00Z");
    assertThat(SendDailyRemindersService.serviceDayPhrase(bot, mondayMorning, "es")).isEqualTo("Hoy");
  }

  @Test
  void serviceDayPhraseRollsToNextDayPastCutoff() {
    Bot bot = weekdayBot();
    // Monday 11:00 Madrid = 09:00 UTC, past the 10:00 cutoff → next service day is Tuesday.
    Instant mondayLate = Instant.parse("2026-06-08T09:00:00Z");
    assertThat(SendDailyRemindersService.serviceDayPhrase(bot, mondayLate, "es"))
        .isEqualTo("El martes");
  }

  @Test
  void serviceDayPhraseAfterFridayCutoffRollsToMonday() {
    Bot bot = weekdayBot();
    // Friday 2026-06-12 11:00 Madrid = 09:00 UTC, past cutoff → Saturday, then next open = Monday.
    Instant fridayLate = Instant.parse("2026-06-12T09:00:00Z");
    assertThat(SendDailyRemindersService.serviceDayPhrase(bot, fridayLate, "es"))
        .isEqualTo("El lunes");
  }

  @Test
  void serviceDayPhraseSaysNextMondayOnTheWeekend() {
    Bot bot = weekdayBot();
    // Sunday 2026-06-07 09:00 Madrid = 07:00 UTC → kitchen closed, next open day is Monday.
    Instant sunday = Instant.parse("2026-06-07T07:00:00Z");
    assertThat(SendDailyRemindersService.serviceDayPhrase(bot, sunday, "es")).isEqualTo("El lunes");
    // Saturday too.
    Instant saturday = Instant.parse("2026-06-06T07:00:00Z");
    assertThat(SendDailyRemindersService.serviceDayPhrase(bot, saturday, "es")).isEqualTo("El lunes");
  }
}
