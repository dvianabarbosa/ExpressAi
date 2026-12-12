package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SendWeeklyMealPlansUseCase;
import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiRequest;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.AiGateway.ToolCall;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.MessageRole;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.MealPlannerSettings;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SendWeeklyMealPlansServiceTest {

  /** Sunday 2026-07-05 18:30 UTC — past the default SUNDAY 18:00 send moment (bot zone
   *  defaults to UTC when no timezone is configured). */
  private static final Instant SUNDAY_EVENING = Instant.parse("2026-07-05T18:30:00Z");
  private static final String PHONE_NUMBER_ID = "PHONE_NUMBER_ID_123";
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final WhatsappJid SENDER = WhatsappJid.of("34611111111@s.whatsapp.net");

  @Mock private BotRepository bots;
  @Mock private ConversationRepository conversations;
  @Mock private WhatsappGateway whatsapp;
  @Mock private AiGateway ai;
  @Mock private Clock clock;
  @Mock private IdGenerator ids;
  @Mock private BotDocumentStorageGateway storage;

  private SendWeeklyMealPlansUseCase service() {
    return new SendWeeklyMealPlansService(bots, conversations, whatsapp, ai, clock, ids, storage);
  }

  private Bot plannerBot() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-1"), "Ana", "Cocina casera. Menú: lentejas.",
        SUNDAY_EVENING.minusSeconds(86400));
    bot.attachWhatsappPhoneNumber(PHONE_NUMBER_ID, "+34600000000",
        SUNDAY_EVENING.minusSeconds(86400));
    bot.setCapabilities(List.of(Bot.CAPABILITY_MEAL_PLANNER), SUNDAY_EVENING.minusSeconds(86400));
    return bot;
  }

  private static MealPlannerSettings subscribed() {
    return new MealPlannerSettings(
        true, SUNDAY_EVENING.minusSeconds(999999), "sin gluten", List.of("champiñones"),
        List.of("lentejas"), 2, "THURSDAY", null, "SUNDAY", 18, null);
  }

  /** A subscribed conversation whose customer messaged an hour ago (24h window open). */
  private Conversation subscribedConversation() {
    Conversation convo = Conversation.start(
        ConversationId.of("c-1"), BOT_ID, SENDER, SUNDAY_EVENING.minusSeconds(999999));
    convo.appendUserMessage(MessageId.of("m-in"), "hola", SUNDAY_EVENING.minusSeconds(3600));
    convo.updateMealPlanner(subscribed(), SUNDAY_EVENING.minusSeconds(3600));
    return convo;
  }

  @Test
  void sendsDuePlanWithinWindow_claimsBeforeSendAndStampsLastSentDate() {
    Conversation convo = subscribedConversation();
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));
    when(ids.newId()).thenReturn("m-plan");
    when(ai.processMessage(any())).thenReturn(new AiResult("📅 Tu plan de la semana…", List.of()));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(SENDER), anyString())).thenReturn("wamid-1");

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isEqualTo(1);
    // The claim guard is stamped for the local day, so this week won't send twice.
    assertThat(convo.mealPlanner().orElseThrow().lastSentDate())
        .isEqualTo(LocalDate.parse("2026-07-05"));
    // The plan text is persisted as an assistant message and sent verbatim.
    assertThat(convo.messages())
        .filteredOn(m -> m.role() == MessageRole.ASSISTANT)
        .extracting(m -> m.content())
        .containsExactly("📅 Tu plan de la semana…");
    verify(whatsapp).sendText(PHONE_NUMBER_ID, SENDER, "📅 Tu plan de la semana…");
    verify(conversations).attachWabaMessageId(MessageId.of("m-plan"), "wamid-1");
    // The generation prompt carries the customer profile and the composition rules, and the
    // request enables the planner tools so the model can attach the calendar file.
    ArgumentCaptor<AiRequest> request = ArgumentCaptor.forClass(AiRequest.class);
    verify(ai).processMessage(request.capture());
    assertThat(request.getValue().personality()).contains("Menú: lentejas");
    assertThat(request.getValue().mealPlannerEnabled()).isTrue();
    assertThat(request.getValue().userMessage())
        .contains("WEEKLY MEAL PLAN")
        .contains("sin gluten")
        .contains("THURSDAY")
        .contains("send_meal_plan_calendar")
        .contains("Do NOT include any payment or checkout link");
  }

  @Test
  void planWithCalendarToolCall_alsoSendsIcsDocument() {
    Conversation convo = subscribedConversation();
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));
    when(ids.newId()).thenReturn("m-plan", "arch-1", "m-doc");
    ToolCall calendar = new ToolCall("send_meal_plan_calendar", java.util.Map.of(
        "events", List.of(
            java.util.Map.of("date", "2026-07-06", "title", "Cena: lentejas"),
            java.util.Map.of("date", "2026-07-09", "title", "Día Ana: cocido"))));
    when(ai.processMessage(any())).thenReturn(new AiResult("📅 Tu plan…", List.of(calendar)));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(SENDER), anyString())).thenReturn("wamid-1");
    when(whatsapp.uploadMedia(eq(PHONE_NUMBER_ID), any(), eq("text/plain"), eq("plan-semanal.ics")))
        .thenReturn("media-1");
    when(whatsapp.sendDocument(PHONE_NUMBER_ID, SENDER, "media-1", null, "plan-semanal.ics"))
        .thenReturn("wamid-doc");

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isEqualTo(1);
    verify(whatsapp).sendText(PHONE_NUMBER_ID, SENDER, "📅 Tu plan…");
    verify(whatsapp).sendDocument(PHONE_NUMBER_ID, SENDER, "media-1", null, "plan-semanal.ics");
    // The thread records both the plan text and the document bubble.
    assertThat(convo.messages())
        .filteredOn(m -> m.role() == MessageRole.ASSISTANT)
        .extracting(m -> m.content())
        .containsExactly("📅 Tu plan…", "[Documento] plan-semanal.ics");
  }

  @Test
  void calendarAttachmentFailure_doesNotCostTheDeliveredPlan() {
    Conversation convo = subscribedConversation();
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));
    when(ids.newId()).thenReturn("m-plan");
    ToolCall calendar = new ToolCall("send_meal_plan_calendar", java.util.Map.of(
        "events", List.of(java.util.Map.of("date", "2026-07-06", "title", "Cena"))));
    when(ai.processMessage(any())).thenReturn(new AiResult("📅 Tu plan…", List.of(calendar)));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(SENDER), anyString())).thenReturn("wamid-1");
    when(whatsapp.uploadMedia(any(), any(), any(), any()))
        .thenThrow(new RuntimeException("media upload rejected"));

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isEqualTo(1);
    assertThat(convo.mealPlanner().orElseThrow().lastSentDate())
        .isEqualTo(LocalDate.parse("2026-07-05"));
  }

  @Test
  void outside24hWindow_skipsWithoutClaimingSoLaterTicksRetry() {
    // Subscribed but the customer never messaged → no service window.
    Conversation convo = Conversation.start(
        ConversationId.of("c-1"), BOT_ID, SENDER, SUNDAY_EVENING.minusSeconds(999999));
    convo.updateMealPlanner(subscribed(), SUNDAY_EVENING.minusSeconds(999999));
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isZero();
    assertThat(convo.mealPlanner().orElseThrow().lastSentDate()).isNull();
    verifyNoInteractions(ai, whatsapp);
  }

  @Test
  void notDueYet_doesNothing() {
    // Monday: send day is SUNDAY.
    when(clock.now()).thenReturn(SUNDAY_EVENING.plusSeconds(86400));
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID))
        .thenReturn(List.of(subscribedConversation()));

    assertThat(service().run().messagesSent()).isZero();
    verifyNoInteractions(ai, whatsapp);
  }

  @Test
  void alreadySentThisLocalDay_doesNotSendAgain() {
    Conversation convo = subscribedConversation();
    convo.updateMealPlanner(
        subscribed().markSent(LocalDate.parse("2026-07-05")), SUNDAY_EVENING.minusSeconds(60));
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));

    assertThat(service().run().messagesSent()).isZero();
    verifyNoInteractions(ai, whatsapp);
  }

  @Test
  void generationFailure_leavesClaimUnstampedForNextTick() {
    Conversation convo = subscribedConversation();
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));
    when(ai.processMessage(any())).thenThrow(new RuntimeException("LLM down"));

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isZero();
    assertThat(convo.mealPlanner().orElseThrow().lastSentDate()).isNull();
    verifyNoInteractions(whatsapp);
  }

  @Test
  void sendFailureAfterClaim_marksMessageFailedAndDropsTheWeek() {
    Conversation convo = subscribedConversation();
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));
    when(ids.newId()).thenReturn("m-plan");
    when(ai.processMessage(any())).thenReturn(new AiResult("📅 Plan…", List.of()));
    when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(whatsapp.sendText(eq(PHONE_NUMBER_ID), eq(SENDER), anyString()))
        .thenThrow(new RuntimeException("Cloud API 500"));

    SendWeeklyMealPlansUseCase.Result result = service().run();

    assertThat(result.messagesSent()).isZero();
    // Claimed before the network send: crash/failure costs the week, never double-sends.
    assertThat(convo.mealPlanner().orElseThrow().lastSentDate())
        .isEqualTo(LocalDate.parse("2026-07-05"));
    verify(conversations).markMessageFailed(eq(MessageId.of("m-plan")), anyString());
  }

  @Test
  void botPausedConversation_isSkipped() {
    Conversation convo = subscribedConversation();
    convo.pauseBot(SUNDAY_EVENING.minusSeconds(60));
    when(clock.now()).thenReturn(SUNDAY_EVENING);
    when(bots.findAllWithCapability(Bot.CAPABILITY_MEAL_PLANNER)).thenReturn(List.of(plannerBot()));
    when(conversations.findWithMealPlannerEnabled(BOT_ID)).thenReturn(List.of(convo));

    assertThat(service().run().messagesSent()).isZero();
    verifyNoInteractions(ai, whatsapp);
  }
}
