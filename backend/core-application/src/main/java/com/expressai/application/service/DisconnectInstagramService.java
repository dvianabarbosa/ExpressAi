package com.expressai.application.service;

import com.expressai.application.port.in.DisconnectInstagramUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class DisconnectInstagramService implements DisconnectInstagramUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public DisconnectInstagramService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Bot disconnect(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    // No remote unsubscribe: dropping the stored token is enough for us to stop replying, and the
    // owner can revoke the app from their Instagram settings. Idempotent like disconnectWhatsapp.
    if (bot.disconnectInstagram(clock.now())) {
      bots.save(bot);
    }
    return bot;
  }
}
