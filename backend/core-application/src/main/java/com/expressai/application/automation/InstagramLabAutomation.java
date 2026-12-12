package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.ConversationChannel;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Instagram Lab: the owner generates a feed post in the bot's own voice from today's business
 *  data, edits it, and publishes it now or on a schedule.
 *
 *  <p>Unlike every other entry in the catalog this one is <em>advertised while ineligible</em> — it
 *  appears, locked, for bots that do not hold {@link Bot#CAPABILITY_INSTAGRAM_LAB}, so an owner can
 *  see what it does and ask for it through the existing request flow. The capability is granted per
 *  bot by the platform, and rendering is separately gated by
 *  {@code expressai.features.instagram-lab-enabled}, so advertising it costs nothing at runtime.
 *
 *  <p>No generic config schema: the whole point of the Lab is its own dedicated surface, and there
 *  is nothing about it that a generic key/value form could usefully edit. */
@Component
public final class InstagramLabAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.INSTAGRAM_LAB,
      "Instagram Lab",
      "Writes and designs a post for your Instagram feed in your bot's own voice, using today's"
          + " dishes, prices and opening hours. You review every post before it goes out, and can"
          + " publish it straight away or schedule it for a time you choose.",
      AutomationCategory.MARKETING,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_INSTAGRAM_LAB),
      AutomationAvailability.ON_DEMAND,
      // SCHEDULED, not because generation is unattended (it never is — the owner clicks Generate
      // and approves every post) but because the publish leg genuinely rides the scheduler tick
      // when the owner picks a time.
      AutomationTrigger.SCHEDULED,
      List.of(),
      Set.of(ConversationChannel.INSTAGRAM),
      true);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    // "Enabled" for the Lab means provisioned and connected — there is no per-bot on/off switch,
    // because the owner turns it on by using it. A bot with the capability but no connected
    // Instagram account cannot generate anything, so it reads as off rather than as ready.
    boolean usable =
        bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB) && bot.instagramUserId().isPresent();
    return new AutomationState(usable, Map.of());
  }
}
