package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Regulated-parking (zona azul / ORA) check from a shared WhatsApp location. Generalist (any bot
 *  category) but gated by the PARKING capability. No config schema: the zone dataset (currently
 *  Castelló de la Plana's ORA), tariffs and schedule are platform-owned; holding the capability is
 *  what switches the behaviour on. */
@Component
public final class ParkingZoneCheckAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.PARKING_ZONE_CHECK,
      "Parking zone check",
      "When a customer shares their location, the bot answers whether they are in a regulated"
          + " parking street (zona azul), with the fee tariff, the maximum stay and whether the"
          + " regulation is active at that moment.",
      AutomationCategory.OPERATIONS,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_PARKING),
      AutomationAvailability.CATALOG,
      AutomationTrigger.EVENT);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    // Active whenever the capability is provisioned — there is no per-bot config yet; the zone
    // dataset is platform-owned (only Castelló de la Plana for now).
    return new AutomationState(
        bot.hasCapability(Bot.CAPABILITY_PARKING), Map.of("city", "Castelló de la Plana"));
  }
}
