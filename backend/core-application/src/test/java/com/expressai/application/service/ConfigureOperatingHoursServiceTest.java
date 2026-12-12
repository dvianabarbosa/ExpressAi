package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfigureOperatingHoursUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.DayHours;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureOperatingHoursServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-29T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private ConfigureOperatingHoursUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ConfigureOperatingHoursService(bots, clock);
  }

  private static Map<DayOfWeek, DayHours> mondayToFriday() {
    Map<DayOfWeek, DayHours> schedule = new EnumMap<>(DayOfWeek.class);
    DayHours window = new DayHours(LocalTime.of(8, 0), LocalTime.of(18, 0));
    schedule.put(DayOfWeek.MONDAY, window);
    schedule.put(DayOfWeek.TUESDAY, window);
    schedule.put(DayOfWeek.WEDNESDAY, window);
    schedule.put(DayOfWeek.THURSDAY, window);
    schedule.put(DayOfWeek.FRIDAY, window);
    return schedule;
  }

  @Test
  void configuresAndSaves() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot result = useCase.configure(new ConfigureOperatingHoursUseCase.Command(
        OWNER, BOT_ID, true, "Europe/Madrid", mondayToFriday()));

    assertThat(result.operatingHoursEnabled()).isTrue();
    assertThat(result.isOpenOn(DayOfWeek.SATURDAY)).isFalse();
    verify(bots).save(bot);
  }

  @Test
  void refusesNonOwners() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u-other"), "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.configure(new ConfigureOperatingHoursUseCase.Command(
            OWNER, BOT_ID, true, "Europe/Madrid", mondayToFriday())))
        .isInstanceOf(BotOwnershipException.class);
    verify(bots, never()).save(any());
  }

  @Test
  void throwsWhenBotMissing() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.configure(new ConfigureOperatingHoursUseCase.Command(
            OWNER, BOT_ID, true, "Europe/Madrid", mondayToFriday())))
        .isInstanceOf(BotNotFoundException.class);
  }
}
