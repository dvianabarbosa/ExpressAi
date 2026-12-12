package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfigureVacationModeUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureVacationModeServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-05T10:00:00Z");
  private static final UserId OWNER = UserId.of("u-1");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private BotRepository bots;
  @Mock private Clock clock;

  private ConfigureVacationModeUseCase useCase;

  @BeforeEach
  void setUp() {
    useCase = new ConfigureVacationModeService(bots, clock);
  }

  @Test
  void enables_a_closure_for_the_owner() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot saved = useCase.configure(new ConfigureVacationModeUseCase.Command(
        OWNER, BOT_ID, true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31),
        "Europe/Madrid", "Volvemos el 1 de septiembre"));

    assertThat(saved.vacationEnabled()).isTrue();
    assertThat(saved.vacation().orElseThrow().returnDate()).isEqualTo(LocalDate.of(2026, 9, 1));
  }

  @Test
  void disabling_clears_the_window() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    useCase.configure(new ConfigureVacationModeUseCase.Command(
        OWNER, BOT_ID, true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31),
        "Europe/Madrid", null));

    Bot saved = useCase.configure(new ConfigureVacationModeUseCase.Command(
        OWNER, BOT_ID, false, null, null, null, null));

    assertThat(saved.vacationEnabled()).isFalse();
    assertThat(saved.vacation()).isEmpty();
  }

  @Test
  void rejects_a_requester_who_does_not_own_the_bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> useCase.configure(new ConfigureVacationModeUseCase.Command(
            UserId.of("someone-else"), BOT_ID, true, LocalDate.of(2026, 8, 6),
            LocalDate.of(2026, 8, 31), "Europe/Madrid", null)))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejects_an_unknown_bot() {
    when(bots.findById(BotId.of("missing"))).thenReturn(Optional.empty());

    assertThatThrownBy(() -> useCase.configure(new ConfigureVacationModeUseCase.Command(
            OWNER, BotId.of("missing"), true, LocalDate.of(2026, 8, 6),
            LocalDate.of(2026, 8, 31), "Europe/Madrid", null)))
        .isInstanceOf(BotNotFoundException.class);
  }

  @Test
  void rejects_end_before_start() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Bot", "p", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(clock.now()).thenReturn(NOW);

    assertThatThrownBy(() -> useCase.configure(new ConfigureVacationModeUseCase.Command(
            OWNER, BOT_ID, true, LocalDate.of(2026, 8, 31), LocalDate.of(2026, 8, 6),
            "Europe/Madrid", null)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
