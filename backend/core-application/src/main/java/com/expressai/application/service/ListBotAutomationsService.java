package com.expressai.application.service;

import com.expressai.application.automation.Automation;
import com.expressai.application.automation.AutomationRegistry;
import com.expressai.application.automation.AutomationState;
import com.expressai.application.port.in.ListBotAutomationsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Lists the automations a bot is eligible for, with their enabled state and config values. Reads
 *  everything through the {@link AutomationRegistry} — eligibility is the only generic rule here;
 *  each automation owns how its own state is read, so this service never changes when one is added. */
@Service
public final class ListBotAutomationsService implements ListBotAutomationsUseCase {

  private final BotRepository bots;
  private final AutomationRegistry registry;

  public ListBotAutomationsService(BotRepository bots, AutomationRegistry registry) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.registry = Objects.requireNonNull(registry, "registry");
  }

  @Override
  public List<BotAutomationView> list(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());
    return registry.all().stream()
        .filter(automation -> isVisible(automation.definition(), bot))
        .map(automation -> toView(automation, bot))
        .toList();
  }

  private static BotAutomationView toView(Automation automation, Bot bot) {
    AutomationDefinition definition = automation.definition();
    if (!isEligible(definition, bot)) {
      // Advertised but not provisioned: show the card, never its state. Reading an automation's
      // state for a bot that lacks its capability would ask it about data it has no business
      // having, so the locked view is deliberately empty rather than "read it and hope".
      return new BotAutomationView(definition, false, Map.of(), true);
    }
    AutomationState state = automation.read(bot);
    return new BotAutomationView(definition, state.enabled(), state.config(), false);
  }

  /** Everything the catalog shows: what the bot may actually use, plus what we advertise to it. */
  private static boolean isVisible(AutomationDefinition definition, Bot bot) {
    if (isEligible(definition, bot)) {
      return true;
    }
    // The bot type still gates an advertised automation — marketing a food-vertical automation to
    // an HR bot would be noise, not a pitch.
    return definition.advertisedWhenIneligible() && definition.appliesTo(bot.category());
  }

  private static boolean isEligible(AutomationDefinition definition, Bot bot) {
    // Two gates: the automation's bot type must match the bot's category (its vertical), and any
    // required capability must be provisioned.
    boolean typeMatches = definition.appliesTo(bot.category());
    boolean capabilityOk =
        definition.isUniversal() || bot.hasCapability(definition.requiredCapability().get());
    return typeMatches && capabilityOk;
  }
}
