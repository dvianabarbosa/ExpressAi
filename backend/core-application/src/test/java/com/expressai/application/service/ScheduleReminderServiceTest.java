package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ScheduleReminderUseCase.Command;
import com.expressai.application.port.in.ScheduleReminderUseCase.Rejected;
import com.expressai.application.port.in.ScheduleReminderUseCase.Result;
import com.expressai.application.port.in.ScheduleReminderUseCase.Scheduled;
import com.expressai.application.port.in.ScheduleReminderUseCase.Reason;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.enums.BotStatus;
import com.expressai.domain.enums.ReplyMode;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Covers {@link ScheduleReminderService}, the collaborator both the {@code set_oneshot_reminder}
 *  chat tool and the voice agent's {@code POST /api/internal/voice/reminders} run through — before
 *  this existed, the logic (and its two hard-won fixes: the 30-day cap and the menu-dish
 *  date-arithmetic bug) lived only inside {@code IngestIncomingWhatsappMessageService}, which is
 *  why the voice agent could promise a reminder it had no way to keep. */
@ExtendWith(MockitoExtension.class)
class ScheduleReminderServiceTest {

  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");
  private static final ConversationId CONVERSATION_ID = ConversationId.of("conv-1");
  private static final Instant NOW = Instant.parse("2026-08-06T09:00:00Z"); // Thu 11:00 Madrid

  @Mock private ConversationRepository conversations;
  @Mock private BotRepository bots;
  @Mock private OneShotReminderRepository reminders;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private ScheduleReminderService service() {
    return new ScheduleReminderService(conversations, bots, reminders, ids, clock);
  }

  private static Bot reminderBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "Cocina casera", NOW.minusSeconds(86400));
    bot.configureDailyReminder(true, "Europe/Madrid", null, NOW.minusSeconds(86400));
    return bot;
  }

  // --- the shared static core, exercised directly the way the chat tool will call it -------------

  @Test
  void rejectsWhenRemindersAreNotEnabledForTheBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "Cocina casera", NOW.minusSeconds(86400));

    Result result = ScheduleReminderService.schedule(
        bot, CONVERSATION_ID, "2026-08-10T10:00", "Avisar", null, NOW, reminders, ids);

    assertThat(result).isEqualTo(new Rejected(Reason.REMINDERS_DISABLED, null));
    verify(reminders, never()).save(any());
  }

  @Test
  void rejectsABlankFireAtIso() {
    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "  ", "Avisar", null, NOW, reminders, ids);
    assertThat(result).isEqualTo(new Rejected(Reason.MISSING_FIRE_AT, null));
  }

  @Test
  void rejectsABlankInstruction() {
    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "2026-08-10T10:00", " ", null, NOW, reminders, ids);
    assertThat(result).isEqualTo(new Rejected(Reason.MISSING_INSTRUCTION, null));
  }

  @Test
  void rejectsAMalformedFireAtIso() {
    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "not-a-date", "Avisar", null, NOW, reminders, ids);
    assertThat(result).isEqualTo(new Rejected(Reason.INVALID_FIRE_AT_FORMAT, null));
  }

  @Test
  void rejectsAFireAtIsoThatIsNotInTheFuture() {
    // NOW is 2026-08-06T09:00Z = 11:00 Europe/Madrid; 10:00 local the same day already passed.
    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "2026-08-06T10:00", "Avisar", null, NOW, reminders, ids);
    assertThat(result).isEqualTo(new Rejected(Reason.NOT_IN_FUTURE, null));
  }

  @Test
  void rejectsAFireAtIsoMoreThanThirtyDaysOut() {
    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "2026-09-10T10:00", "Avisar", null, NOW, reminders, ids);
    assertThat(result).isEqualTo(new Rejected(Reason.TOO_FAR_OUT, null));
  }

  @Test
  void acceptsTheMotivatingCaseTwentySixDaysOut() {
    // F2 (review): the incident that started this feature — a customer on 6 August asking to be
    // reminded on 1 September, ~26 days out — was previously only exercised through a mocked
    // controller test. Existing coverage of the cap was 4 days (accepted) and ~35 days
    // (rejected); neither goes through the real day-count arithmetic anywhere near the boundary
    // this specific case sits at. If MAX_DAYS_OUT's arithmetic ever regressed to, say, three
    // weeks, this is the test that would catch it — the others wouldn't.
    when(ids.newId()).thenReturn("reminder-26d");

    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "2026-09-01T10:00", "El negocio ha reabierto", null, NOW,
        reminders, ids);

    assertThat(result).isInstanceOf(Scheduled.class);
    Scheduled scheduled = (Scheduled) result;
    assertThat(scheduled.fireAt())
        .isEqualTo(java.time.LocalDateTime.parse("2026-09-01T10:00")
            .atZone(ZoneId.of("Europe/Madrid")).toInstant());
    verify(reminders).save(any());
  }

  @Test
  void schedulesSuccessfullyAndPersistsAOneShotReminder() {
    when(ids.newId()).thenReturn("reminder-1");

    Result result = ScheduleReminderService.schedule(
        reminderBot(), CONVERSATION_ID, "2026-08-10T10:00", "Recuerda el pedido", null, NOW,
        reminders, ids);

    ArgumentCaptor<OneShotReminder> saved = ArgumentCaptor.forClass(OneShotReminder.class);
    verify(reminders).save(saved.capture());
    assertThat(saved.getValue().id().value()).isEqualTo("reminder-1");
    assertThat(saved.getValue().conversationId()).isEqualTo(CONVERSATION_ID);
    assertThat(saved.getValue().instruction()).isEqualTo("Recuerda el pedido");
    assertThat(saved.getValue().fireAt())
        .isEqualTo(java.time.LocalDateTime.parse("2026-08-10T10:00").atZone(ZoneId.of("Europe/Madrid")).toInstant());

    assertThat(result).isInstanceOf(Scheduled.class);
    Scheduled scheduled = (Scheduled) result;
    assertThat(scheduled.reminderId()).isEqualTo("reminder-1");
    assertThat(scheduled.zone()).isEqualTo(ZoneId.of("Europe/Madrid"));
  }

  @Test
  void defaultsToTheBotTimezoneWhenTheBotHasNoReminderTimezoneConfigured() {
    // F1 (review): passing a zone explicitly here would store a non-null reminder timezone and
    // never reach .orElse(bot.zone()) at all — the test would keep passing with the fallback
    // deleted. Since V104 that fallback is the bot's business timezone, never UTC.
    // configureDailyReminder itself refuses enabled=true with a blank timezone (requireNonBlank),
    // so the only way to reach a bot in this state is a rehydrate-style construction — the same
    // "bypasses lifecycle invariants, trusted to reflect a previously saved row" shape
    // Bot.rehydrate's own javadoc describes — with dailyReminderTimezone left null.
    Bot bot = Bot.rehydrate(
        BOT_ID, OWNER, "Helper", "Friendly", null,
        null, null, null, null,
        BotStatus.CREATED, ReplyMode.ALL, java.util.List.of(), null, "es",
        null, java.util.List.of(),
        true, null, null, null, null, java.util.List.of(), null,
        false, null, null, null,
        false, 0,
        false, null, Map.of(),
        null, null, java.util.List.of(),
        NOW.minusSeconds(86400), NOW.minusSeconds(86400));
    when(ids.newId()).thenReturn("reminder-2");

    Result result = ScheduleReminderService.schedule(
        bot, CONVERSATION_ID, "2026-08-10T10:00", "Avisar", null, NOW, reminders, ids);

    Scheduled scheduled = (Scheduled) result;
    assertThat(scheduled.zone()).isEqualTo(ZoneId.of(Bot.DEFAULT_TIMEZONE));
  }

  @Test
  void vacationDoesNotBlockSchedulingAReminder() {
    // The exact scenario this feature exists for: "the kitchen is closed until 1 September, remind
    // me when you reopen" must still work while the bot is on vacation.
    Bot bot = reminderBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "Europe/Madrid", null,
        NOW.minusSeconds(86400));
    when(ids.newId()).thenReturn("reminder-3");

    Result result = ScheduleReminderService.schedule(
        bot, CONVERSATION_ID, "2026-09-01T10:00", "El negocio ha reabierto", null, NOW, reminders,
        ids);

    assertThat(result).isInstanceOf(Scheduled.class);
    verify(reminders).save(any());
  }

  // --- menuDish resolution: the date comes from the weekly menu, never the model's own math -------

  @Test
  void resolvesAMenuDishReminderAgainstTheWeeklyMenuInsteadOfTrustingTheModelsDate() {
    Bot bot = reminderBot();
    // Thursday 2026-08-06 is "Sopa"; the next "Feijoada" is Monday 2026-08-10. The model's
    // fireAtIso below deliberately guesses the WRONG date (the very bug this feature exists to
    // prevent) — only the time-of-day (10:00) should be trusted.
    bot.setDailyReminderValues(
        Map.of(DayOfWeek.MONDAY, "Feijoada", DayOfWeek.THURSDAY, "Sopa"), Map.of(),
        NOW.minusSeconds(86400));
    when(ids.newId()).thenReturn("reminder-4");

    Result result = ScheduleReminderService.schedule(
        bot, CONVERSATION_ID, "2026-08-07T10:00", "Recuerda el día de feijoada", "Feijoada", NOW,
        reminders, ids);

    Scheduled scheduled = (Scheduled) result;
    assertThat(scheduled.fireAt())
        .isEqualTo(java.time.LocalDateTime.parse("2026-08-10T10:00")
            .atZone(ZoneId.of("Europe/Madrid")).toInstant());
  }

  @Test
  void rejectsAMenuDishNotOnTheWeeklyMenu() {
    Bot bot = reminderBot();
    bot.setDailyReminderValues(Map.of(DayOfWeek.MONDAY, "Feijoada"), Map.of(),
        NOW.minusSeconds(86400));

    Result result = ScheduleReminderService.schedule(
        bot, CONVERSATION_ID, "2026-08-07T10:00", "Recuerda", "Moqueca", NOW, reminders, ids);

    assertThat(result).isEqualTo(new Rejected(Reason.MENU_DISH_NOT_FOUND, "Moqueca"));
  }

  // --- the Command-based entry point used by the voice controller: resolves bot/conversation itself

  @Test
  void commandEntryPointResolvesTheConversationAndBotThenSchedules() {
    Bot bot = reminderBot();
    Conversation conversation = Conversation.start(
        CONVERSATION_ID, BOT_ID, WhatsappJid.of("34600000092@s.whatsapp.net"), NOW.minusSeconds(60));
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(conversation));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("reminder-5");

    Result result = service().schedule(
        new Command("conv-1", "2026-08-10T10:00", "Avisar", null));

    assertThat(result).isInstanceOf(Scheduled.class);
    verify(reminders).save(any());
  }

  @Test
  void commandEntryPointFailsFastOnAnUnknownConversation() {
    when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.empty());

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().schedule(
            new Command("conv-1", "2026-08-10T10:00", "Avisar", null)))
        .isInstanceOf(ConversationNotFoundException.class);
  }

  @Test
  void anOwnersCallSchedulesTheirOwnReminderAndAFormerAdminsStaysACustomers() {
    for (String phone : new String[] {"34600000091", "34600000092"}) {
      Bot bot = reminderBot();
      bot.linkAdminPhone("34600000091", NOW.minusSeconds(3600));
      Conversation thread = Conversation.start(CONVERSATION_ID, BOT_ID,
          WhatsappJid.of(phone + "@s.whatsapp.net"), null, NOW.minusSeconds(3600));
      thread.markOwnerAdmin();
      when(conversations.findById(CONVERSATION_ID)).thenReturn(Optional.of(thread));
      when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
      when(clock.now()).thenReturn(NOW);
      when(ids.newId()).thenReturn("r-" + phone);

      service().schedule(new Command(CONVERSATION_ID.value(), "2026-08-10T10:00", "Llamar", null));
    }

    ArgumentCaptor<OneShotReminder> saved = ArgumentCaptor.forClass(OneShotReminder.class);
    verify(reminders, org.mockito.Mockito.times(2)).save(saved.capture());
    assertThat(saved.getAllValues()).extracting(OneShotReminder::forOwner).containsExactly(true, false);
  }
}
