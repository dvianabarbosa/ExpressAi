package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ConfigureOwnerAlertsUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureOwnerAlertsServiceTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final UserId OWNER = UserId.of("u-1");

  @Mock private BotRepository bots;
  @Mock private Clock clock;
  private ConfigureOwnerAlertsService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new ConfigureOwnerAlertsService(bots, clock);
    bot = Bot.create(BOT_ID, OWNER, "Ana", "p", NOW.minusSeconds(100));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  @Test
  void storesEnabledAndScope() {
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Bot saved = service.configure(new Command(OWNER, BOT_ID, false, "handoff_only"));

    assertThat(saved.ownerAlertsEnabled()).isFalse();
    assertThat(saved.ownerAlertsScope()).isEqualTo(OwnerAlertScope.HANDOFF_ONLY);
  }

  @Test
  void aBlankScopeKeepsTheCurrentOne() {
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));
    bot.configureOwnerAlerts(true, OwnerAlertScope.NEW_ONLY, NOW.minusSeconds(50));

    Bot saved = service.configure(new Command(OWNER, BOT_ID, true, null));

    assertThat(saved.ownerAlertsScope()).isEqualTo(OwnerAlertScope.NEW_ONLY);
  }

  @Test
  void anUnknownScopeIsRejected() {
    assertThatThrownBy(() -> service.configure(new Command(OWNER, BOT_ID, true, "LOUD")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("scope");
  }

  @Test
  void aStrangerCannotConfigureTheBot() {
    assertThatThrownBy(() ->
        service.configure(new Command(UserId.of("someone-else"), BOT_ID, true, "ALL")))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void aNullEnabledKeepsTheCurrentValue() {
    when(clock.now()).thenReturn(NOW);
    when(bots.save(any())).thenAnswer(inv -> inv.getArgument(0));
    bot.configureOwnerAlerts(true, OwnerAlertScope.ALL, NOW.minusSeconds(50));

    Bot saved = service.configure(new Command(OWNER, BOT_ID, null, "NEW_ONLY"));

    assertThat(saved.ownerAlertsEnabled()).isTrue();
    assertThat(saved.ownerAlertsScope()).isEqualTo(OwnerAlertScope.NEW_ONLY);
  }
}
