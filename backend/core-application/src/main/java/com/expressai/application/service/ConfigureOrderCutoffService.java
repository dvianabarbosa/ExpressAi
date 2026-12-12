package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureOrderCutoffService implements ConfigureOrderCutoffUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureOrderCutoffService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    bot.configureOrderCutoff(
        command.enabled(),
        command.hour(),
        command.minute(),
        command.timezone(),
        clock.now());
    return bots.save(bot);
  }
}
