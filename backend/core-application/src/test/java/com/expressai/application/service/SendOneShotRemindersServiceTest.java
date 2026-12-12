package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.AiGateway;
import com.expressai.application.port.out.AiGateway.AiResult;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.WhatsappGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Instant;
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
class SendOneShotRemindersServiceTest {

  // 2026-06-16T06:00Z is a Tuesday — "feijoada day" in the base menu.
  private static final Instant NOW = Instant.parse("2026-06-16T06:00:00Z");
  private static final Instant EARLIER = NOW.minusSeconds(100_000);
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final ConversationId CONV_ID = ConversationId.of("c1");
  private static final WhatsappJid JID = WhatsappJid.of("34600000091@s.whatsapp.net");
  private static final String DISH = "Feijoada Leve";

  @Mock private OneShotReminderRepository reminders;
  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private WhatsappGateway whatsapp;
  @Mock private AiGateway ai;
  @Mock private Clock clock;
  @Mock private IdGenerator ids;

  private SendOneShotRemindersService service;

  @BeforeEach
  void setUp() {
    service = new SendOneShotRemindersService(
        reminders, conversations, bots, whatsapp, ai, clock, ids);
    when(clock.now()).thenReturn(NOW);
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
        java.util.Optional.of(Conversation.start(CONV_ID, BOT_ID, JID, EARLIER)));
    when(bots.findById(BOT_ID)).thenReturn(java.util.Optional.of(bot));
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
    prime(botWithFeijoadaOn(null), dishReminder(NOW, null));

    service.run();

    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("¡Hoy hay feijoada!"));
    verify(reminders, never()).delete(any());
  }

  /** An owner's reminder goes out word for word, without a model call. Two reasons, and both
   *  matter: bot.personality() is the CUSTOMER persona, which must never appear in an owner
   *  thread (spec 2026-08-29-owner-admin-agent), and an owner who wrote a note wants the note —
   *  not a rewrite of it. */
  @Test
  void anOwnerRemindersTextIsSentVerbatimWithoutCallingTheModel() {
    Conversation ownerThread = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    ownerThread.markOwnerAdmin();
    when(reminders.findDue(NOW)).thenReturn(List.of(dishReminder(NOW, null)));
    when(conversations.findById(CONV_ID)).thenReturn(java.util.Optional.of(ownerThread));
    when(bots.findById(BOT_ID)).thenReturn(java.util.Optional.of(botWithFeijoadaOn(null)));
    lenient().when(ids.newId()).thenReturn("m1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(reminders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.x");

    service.run();

    verify(ai, never()).processMessage(any());
    org.mockito.ArgumentCaptor<String> sent =
        org.mockito.ArgumentCaptor.forClass(String.class);
    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), sent.capture());
    assertThat(sent.getValue()).startsWith("⏰ ");
    assertThat(sent.getValue()).contains(dishReminder(NOW, null).instruction());
  }

  /** The customer reminder automation (dailyReminderEnabled) gates CUSTOMER reminders. The
   *  owner's own reminder was scheduled with that gate waived (ScheduleReminderService), so the
   *  firing side must waive it too — otherwise the row is stored, skipped every tick and never
   *  arrives (prod, 2026-09-02: the ExpressAi bot has the automation off). */
  @Test
  void anOwnerReminderFiresEvenWithTheCustomerAutomationOff() {
    Bot bot = botWithFeijoadaOn(null);
    bot.configureDailyReminder(false, "UTC", null, EARLIER);
    assertThat(bot.dailyReminderEnabled()).isFalse();
    Conversation ownerThread = Conversation.start(CONV_ID, BOT_ID, JID, EARLIER);
    ownerThread.markOwnerAdmin();
    when(reminders.findDue(NOW)).thenReturn(List.of(dishReminder(NOW, null)));
    when(conversations.findById(CONV_ID)).thenReturn(java.util.Optional.of(ownerThread));
    when(bots.findById(BOT_ID)).thenReturn(java.util.Optional.of(bot));
    lenient().when(ids.newId()).thenReturn("m1");
    lenient().when(conversations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(reminders.save(any())).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(whatsapp.sendText(any(), any(), any())).thenReturn("wamid.x");

    service.run();

    verify(whatsapp).sendText(eq("PNID_1"), eq(JID), eq("⏰ Recordar feijoada"));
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
    when(reminders.findDue(NOW)).thenReturn(List.of(dishReminder(NOW, null)));
    when(conversations.findById(CONV_ID)).thenReturn(java.util.Optional.of(dashboard));
    when(bots.findById(BOT_ID)).thenReturn(java.util.Optional.of(numberless));
    when(ids.newId()).thenReturn("m1");

    var result = service.run();

    org.assertj.core.api.Assertions.assertThat(result.messagesSent()).isEqualTo(1);
    org.assertj.core.api.Assertions.assertThat(dashboard.messages())
        .extracting(m -> m.content()).containsExactly("⏰ Recordar feijoada");
    org.assertj.core.api.Assertions.assertThat(dashboard.messages().get(0).origin())
        .contains(com.expressai.domain.enums.MessageOrigin.PROACTIVE);
    org.mockito.Mockito.verifyNoInteractions(whatsapp, ai);
  }
}
