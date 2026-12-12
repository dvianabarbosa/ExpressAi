package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.CreateCommand;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.DeleteCommand;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.Draft;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.Query;
import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.UpdateCommand;
import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ManageAnnouncementSchedulesServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-03T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private AnnouncementScheduleRepository schedules;
  private ManageAnnouncementSchedulesService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    schedules = mock(AnnouncementScheduleRepository.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "id_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(schedules.save(any())).thenAnswer(i -> i.getArgument(0));
    service = new ManageAnnouncementSchedulesService(bots, schedules, ids, clock);
  }

  private Bot botWithCapability() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_SCHEDULED_ANNOUNCEMENTS), NOW);
    return bot;
  }

  private Draft draft() {
    return new Draft(
        "Promo semanal", "promo_junio", "es", List.of(), List.of("Ana"), List.of(),
        List.of(), Set.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), 10, 30, "Europe/Madrid", true);
  }

  @Test
  void createsScheduleForCapableOwnedBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));

    AnnouncementSchedule created = service.create(new CreateCommand(OWNER, BOT_ID, draft()));

    assertThat(created.name()).isEqualTo("Promo semanal");
    assertThat(created.sendDays()).containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
    assertThat(created.sendHour()).isEqualTo(10);
    assertThat(created.sendMinute()).isEqualTo(30);
    verify(schedules).save(created);
  }

  @Test
  void rejectsMutationWithoutTheCapability() {
    when(bots.findById(BOT_ID))
        .thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));

    assertThatThrownBy(() -> service.create(new CreateCommand(OWNER, BOT_ID, draft())))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(schedules, never()).save(any());
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));

    assertThatThrownBy(() ->
        service.create(new CreateCommand(UserId.of("intruder"), BOT_ID, draft())))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejectsInvalidValues() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));

    Draft noDays = new Draft("Promo", "tpl", "es", List.of(), List.of(), List.of(), List.of(),
        Set.of(), 10, 0, "Europe/Madrid", true);
    assertThatThrownBy(() -> service.create(new CreateCommand(OWNER, BOT_ID, noDays)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("send day");

    Draft badZone = new Draft("Promo", "tpl", "es", List.of(), List.of(), List.of(), List.of(),
        Set.of(DayOfWeek.MONDAY), 10, 0, "Mars/Olympus", true);
    assertThatThrownBy(() -> service.create(new CreateCommand(OWNER, BOT_ID, badZone)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("timezone");

    Draft badHour = new Draft("Promo", "tpl", "es", List.of(), List.of(), List.of(), List.of(),
        Set.of(DayOfWeek.MONDAY), 24, 0, "Europe/Madrid", true);
    assertThatThrownBy(() -> service.create(new CreateCommand(OWNER, BOT_ID, badHour)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sendHour");
  }

  @Test
  void updateEditsAnExistingScheduleOfTheSameBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));
    AnnouncementSchedule existing = AnnouncementSchedule.create(
        AnnouncementScheduleId.of("as_1"), BOT_ID, "Vieja", "tpl", "es", List.of(), List.of(),
        List.of(), List.of(), Set.of(DayOfWeek.MONDAY), 9, 0, "Europe/Madrid", true, NOW);
    when(schedules.findById(AnnouncementScheduleId.of("as_1")))
        .thenReturn(Optional.of(existing));

    AnnouncementSchedule updated = service.update(new UpdateCommand(
        OWNER, BOT_ID, AnnouncementScheduleId.of("as_1"), draft()));

    assertThat(updated.name()).isEqualTo("Promo semanal");
    assertThat(updated.sendHour()).isEqualTo(10);
    verify(schedules).save(existing);
  }

  @Test
  void updateRejectsScheduleOfAnotherBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));
    AnnouncementSchedule foreign = AnnouncementSchedule.create(
        AnnouncementScheduleId.of("as_1"), BotId.of("other"), "X", "tpl", "es", List.of(),
        List.of(), List.of(), List.of(), Set.of(DayOfWeek.MONDAY), 9, 0, "Europe/Madrid", true,
        NOW);
    when(schedules.findById(AnnouncementScheduleId.of("as_1")))
        .thenReturn(Optional.of(foreign));

    assertThatThrownBy(() -> service.update(new UpdateCommand(
        OWNER, BOT_ID, AnnouncementScheduleId.of("as_1"), draft())))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("unknown announcement schedule");
  }

  @Test
  void deleteRemovesOnlyOwnSchedule() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapability()));
    AnnouncementSchedule foreign = AnnouncementSchedule.create(
        AnnouncementScheduleId.of("as_1"), BotId.of("other"), "X", "tpl", "es", List.of(),
        List.of(), List.of(), List.of(), Set.of(DayOfWeek.MONDAY), 9, 0, "Europe/Madrid", true,
        NOW);
    when(schedules.findById(AnnouncementScheduleId.of("as_1")))
        .thenReturn(Optional.of(foreign));

    service.delete(new DeleteCommand(OWNER, BOT_ID, AnnouncementScheduleId.of("as_1")));

    verify(schedules, never()).delete(any());
  }

  @Test
  void listOnlyNeedsOwnership() {
    // Listing works even without the capability so a revoked bot still sees existing rows.
    when(bots.findById(BOT_ID))
        .thenReturn(Optional.of(Bot.create(BOT_ID, OWNER, "Bot", "p", NOW)));
    when(schedules.findByBotId(BOT_ID)).thenReturn(List.of());

    assertThat(service.list(new Query(OWNER, BOT_ID))).isEmpty();
  }
}
