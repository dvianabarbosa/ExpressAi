package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RunDueAnnouncementSchedulesUseCase.Result;
import com.expressai.application.port.in.SendAnnouncementUseCase;
import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.BroadcastId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.WhatsappJid;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RunDueAnnouncementSchedulesServiceTest {

  // A Wednesday, 10:00 in Europe/Madrid (08:00 UTC, summer time).
  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private AnnouncementScheduleRepository schedules;
  private BotRepository bots;
  private ConversationRepository conversations;
  private SendAnnouncementUseCase sendAnnouncement;
  private RunDueAnnouncementSchedulesService service;

  @BeforeEach
  void setUp() {
    schedules = mock(AnnouncementScheduleRepository.class);
    bots = mock(BotRepository.class);
    conversations = mock(ConversationRepository.class);
    sendAnnouncement = mock(SendAnnouncementUseCase.class);
    Clock clock = () -> NOW;
    when(schedules.save(any())).thenAnswer(i -> i.getArgument(0));
    when(sendAnnouncement.run(any()))
        .thenReturn(new SendAnnouncementUseCase.Result(BroadcastId.of("bc_1"), 2, 2));
    service = new RunDueAnnouncementSchedulesService(
        schedules, bots, conversations, sendAnnouncement, clock);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS), NOW);
    return bot;
  }

  private AnnouncementSchedule schedule(
      Set<DayOfWeek> days, int hour, int minute, List<String> recipientIds) {
    return AnnouncementSchedule.create(
        AnnouncementScheduleId.of("as_1"), BOT_ID, "Promo semanal", "promo_junio", "es",
        List.of(), List.of("Ana"), List.of("", "MARKETING_OPT_OUT"),
        recipientIds.stream().map(ConversationId::of).toList(),
        days, hour, minute, "Europe/Madrid", true, NOW);
  }

  private Conversation convo(String id, String num) {
    return Conversation.start(
        ConversationId.of(id), BOT_ID, WhatsappJid.of(num + "@s.whatsapp.net"), NOW);
  }

  @Test
  void dispatchesDueScheduleAsOwnerAndClaimsTheDay() {
    AnnouncementSchedule due =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of("c1", "c2"));
    when(schedules.findAllEnabled()).thenReturn(List.of(due));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    Result result = service.run();

    assertThat(result.schedulesRun()).isEqualTo(1);
    assertThat(result.messagesSent()).isEqualTo(2);

    ArgumentCaptor<SendAnnouncementUseCase.Command> command =
        ArgumentCaptor.forClass(SendAnnouncementUseCase.Command.class);
    verify(sendAnnouncement).run(command.capture());
    assertThat(command.getValue().requesterId()).isEqualTo(OWNER);
    assertThat(command.getValue().templateName()).isEqualTo("promo_junio");
    assertThat(command.getValue().bodyParams()).containsExactly("Ana");
    assertThat(command.getValue().recipients())
        .containsExactly(ConversationId.of("c1"), ConversationId.of("c2"));

    // The local day is claimed (persisted) so the next tick won't fire again.
    verify(schedules).save(due);
    assertThat(due.lastSentDate()).isEqualTo(LocalDate.of(2026, 6, 3));
  }

  @Test
  void firesAtMostOncePerLocalDay() {
    AnnouncementSchedule due =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of("c1"));
    due.markSent(LocalDate.of(2026, 6, 3), NOW);
    when(schedules.findAllEnabled()).thenReturn(List.of(due));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    Result result = service.run();

    assertThat(result.schedulesRun()).isZero();
    verify(sendAnnouncement, never()).run(any());
  }

  @Test
  void skipsWhenTodayIsNotAConfiguredDay() {
    AnnouncementSchedule notToday =
        schedule(Set.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), 9, 0, List.of("c1"));
    when(schedules.findAllEnabled()).thenReturn(List.of(notToday));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThat(service.run().schedulesRun()).isZero();
    verify(sendAnnouncement, never()).run(any());
  }

  @Test
  void skipsBeforeTheConfiguredLocalTime() {
    AnnouncementSchedule later =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 18, 0, List.of("c1"));
    when(schedules.findAllEnabled()).thenReturn(List.of(later));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThat(service.run().schedulesRun()).isZero();
    verify(sendAnnouncement, never()).run(any());
  }

  @Test
  void emptySelectionTargetsAllContactsStillOptedIn() {
    AnnouncementSchedule allContacts =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of());
    when(schedules.findAllEnabled()).thenReturn(List.of(allContacts));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    Conversation optedOut = convo("c2", "34600000002");
    optedOut.optOutOfMarketing(NOW);
    Conversation hidden = convo("c3", "34600000003");
    hidden.hide(NOW);
    when(conversations.findByBotId(BOT_ID))
        .thenReturn(List.of(convo("c1", "34600000001"), optedOut, hidden));

    service.run();

    ArgumentCaptor<SendAnnouncementUseCase.Command> command =
        ArgumentCaptor.forClass(SendAnnouncementUseCase.Command.class);
    verify(sendAnnouncement).run(command.capture());
    assertThat(command.getValue().recipients()).containsExactly(ConversationId.of("c1"));
  }

  @Test
  void skipsBotWithoutTheCapability() {
    AnnouncementSchedule due =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of("c1"));
    Bot revoked = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    revoked.attachWhatsappPhoneNumber("pnid_1", "+34999", NOW);
    when(schedules.findAllEnabled()).thenReturn(List.of(due));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(revoked));

    assertThat(service.run().schedulesRun()).isZero();
    verify(sendAnnouncement, never()).run(any());
  }

  @Test
  void claimsTheDayEvenWhenNoContactIsEligible() {
    AnnouncementSchedule allContacts =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of());
    when(schedules.findAllEnabled()).thenReturn(List.of(allContacts));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(conversations.findByBotId(BOT_ID)).thenReturn(List.of());

    Result result = service.run();

    assertThat(result.messagesSent()).isZero();
    verify(sendAnnouncement, never()).run(any());
    verify(schedules).save(allContacts);
    assertThat(allContacts.lastSentDate()).isEqualTo(LocalDate.of(2026, 6, 3));
  }

  @Test
  void oneFailingScheduleDoesNotBlockTheOthers() {
    AnnouncementSchedule broken =
        schedule(Set.of(DayOfWeek.WEDNESDAY), 9, 30, List.of("c1"));
    AnnouncementSchedule healthy = AnnouncementSchedule.create(
        AnnouncementScheduleId.of("as_2"), BOT_ID, "Otra", "promo_junio", "es",
        List.of(), List.of(), List.of(), List.of(ConversationId.of("c9")),
        Set.of(DayOfWeek.WEDNESDAY), 9, 30, "Europe/Madrid", true, NOW);
    when(schedules.findAllEnabled()).thenReturn(List.of(broken, healthy));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(sendAnnouncement.run(any()))
        .thenThrow(new RuntimeException("template rejected"))
        .thenReturn(new SendAnnouncementUseCase.Result(BroadcastId.of("bc_2"), 1, 1));

    Result result = service.run();

    assertThat(result.schedulesConsidered()).isEqualTo(2);
    assertThat(result.schedulesRun()).isEqualTo(1);
    assertThat(result.messagesSent()).isEqualTo(1);
  }
}
