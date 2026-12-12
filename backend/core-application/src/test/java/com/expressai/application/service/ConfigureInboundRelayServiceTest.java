package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureInboundRelayServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-20T08:00:00Z");
  private static final BotId BOT_ID = BotId.of("bot-1");
  private static final UserId OWNER = UserId.of("u-1");

  @Mock private BotRepository bots;
  private ConfigureInboundRelayService service;
  private Bot bot;

  @BeforeEach
  void setUp() {
    service = new ConfigureInboundRelayService(bots, () -> NOW);
    bot = Bot.create(BOT_ID, OWNER, "B", "p", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INTEGRATIONS), NOW);
  }

  @Test
  void theOwnerCanTurnItOnAndOff() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    service.setRelayOnly(OWNER, BOT_ID, true);
    assertThat(bot.inboundRelayOnly()).isTrue();
    service.setRelayOnly(OWNER, BOT_ID, false);
    assertThat(bot.inboundRelayOnly()).isFalse();
    verify(bots, org.mockito.Mockito.times(2)).save(bot);
  }

  @Test
  void someoneElseCannotChangeIt() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    assertThatThrownBy(() -> service.setRelayOnly(UserId.of("intruder"), BOT_ID, true))
        .isInstanceOf(RuntimeException.class);
    assertThat(bot.inboundRelayOnly()).isFalse();
    verify(bots, never()).save(bot);
  }

  @Test
  void anUnknownBotIsNotFound() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.setRelayOnly(OWNER, BOT_ID, true))
        .isInstanceOf(BotNotFoundException.class);
  }

  @Test
  void turningItOnWithoutTheIntegrationsCapabilityIsRefused() {
    bot.setCapabilities(List.of(), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    assertThatThrownBy(() -> service.setRelayOnly(OWNER, BOT_ID, true))
        .isInstanceOf(IllegalStateException.class);
    verify(bots, never()).save(bot);
  }

  @Test
  void turningItOffNeverNeedsTheCapability() {
    bot.setInboundRelayOnly(true, NOW);
    bot.setCapabilities(List.of(), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    service.setRelayOnly(OWNER, BOT_ID, false);
    assertThat(bot.inboundRelayOnly()).isFalse();
  }
}
