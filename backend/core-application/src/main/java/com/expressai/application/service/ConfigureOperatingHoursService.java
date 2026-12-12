package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureOperatingHoursUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureOperatingHoursService implements ConfigureOperatingHoursUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureOperatingHoursService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    bot.configureOperatingHours(
        command.enabled(), command.timezone(), command.schedule(), clock.now());
    return bots.save(bot);
  }
}
