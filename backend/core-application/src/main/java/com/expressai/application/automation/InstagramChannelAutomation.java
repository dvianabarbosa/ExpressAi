package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Instagram DM auto-replies. Generalist (any bot category) but gated by the INSTAGRAM
 *  capability. No generic config schema: enabling means connecting the Instagram account via
 *  Business Login, which lives on the bot page's connection card — this catalog entry is the
 *  read-only summary. */
@Component
public final class InstagramChannelAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.INSTAGRAM_CHANNEL,
      "Instagram DM auto-replies",
      "Connects the bot to an Instagram professional account so it answers Instagram direct"
          + " messages with the same personality and knowledge as WhatsApp. Replies only to"
          + " customer-initiated messages, per Instagram policy.",
      AutomationCategory.ENGAGEMENT,
      BotCategory.GENERAL,
      Optional.of(Bot.CAPABILITY_INSTAGRAM),
      AutomationAvailability.CATALOG,
      AutomationTrigger.EVENT,
      java.util.Set.of(com.expressai.domain.enums.ConversationChannel.INSTAGRAM));

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("username", bot.instagramUsername().orElse(null));
    config.put("tokenExpiresAt",
        bot.instagramTokenExpiresAt().map(Object::toString).orElse(null));
    return new AutomationState(bot.isInstagramConnected(), config);
  }
}
