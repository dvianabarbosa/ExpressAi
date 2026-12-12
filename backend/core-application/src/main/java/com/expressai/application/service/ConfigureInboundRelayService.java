package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureInboundRelayUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureInboundRelayService implements ConfigureInboundRelayUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureInboundRelayService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public void setRelayOnly(UserId userId, BotId botId, boolean relayOnly) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    if (relayOnly && !bot.hasCapability(Bot.CAPABILITY_INTEGRATIONS)) {
      throw new IllegalStateException("Relay-only needs the Integrations capability");
    }
    bot.setInboundRelayOnly(relayOnly, clock.now());
    bots.save(bot);
  }
}
