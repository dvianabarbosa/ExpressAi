package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureDailyReminderUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureDailyReminderService implements ConfigureDailyReminderUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureDailyReminderService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId()).orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    java.time.Instant now = clock.now();
    bot.configureDailyReminder(
        command.enabled(),
        command.timezone(),
        command.instruction(),
        now);
    bot.setDailyReminderTemplate(
        command.templateName(),
        command.templateLanguage(),
        command.templateParams(),
        now);
    bot.setDailyReminderFeedUrl(command.feedUrl(), now);
    bot.setDailyReminderValues(command.weeklyValues(), command.dateOverrides(), now);
    bot.setDailyReminderPrices(
        command.weeklyValuePrices(), command.dateOverridePrices(), now);
    return bots.save(bot);
  }
}
