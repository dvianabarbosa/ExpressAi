package com.expressai.application.service;

import com.expressai.application.port.in.ConfigureOwnerAlertsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ConfigureOwnerAlertsService implements ConfigureOwnerAlertsUseCase {

  private final BotRepository bots;
  private final Clock clock;

  public ConfigureOwnerAlertsService(BotRepository bots, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public Bot configure(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    OwnerAlertScope scope = bot.ownerAlertsScope();
    if (command.scope() != null && !command.scope().isBlank()) {
      try {
        scope = OwnerAlertScope.valueOf(command.scope().trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ex) {
        throw new IllegalArgumentException(
            "scope must be one of ALL, NEW_ONLY, HANDOFF_ONLY (got '" + command.scope() + "')");
      }
    }
    boolean enabled = command.enabled() == null ? bot.ownerAlertsEnabled() : command.enabled();
    bot.configureOwnerAlerts(enabled, scope, clock.now());
    return bots.save(bot);
  }
}
