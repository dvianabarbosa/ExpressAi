package com.expressai.application.automation;

import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Opens the kitchen for a delivery day once enough rations have been pledged. Food/delivery only.
 *  Its config (min rations, prepay) keeps its bespoke panel for now — no generic editor yet. */
@Component
public final class BatchPreorderAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.BATCH_PREORDER,
      "Batch pre-order",
      "Opens the kitchen for a delivery day once enough rations have been pledged.",
      AutomationCategory.OPERATIONS,
      BotCategory.FOOD,
      Optional.of(Bot.CAPABILITY_FOOD_ORDERING),
      AutomationAvailability.CATALOG,
      AutomationTrigger.SCHEDULED,
      // Pledges + Bizum prepay links work in Instagram DMs too; only the broadcast
      // quick-reply buttons are WhatsApp-specific.
      AutomationDefinition.ALL_CHANNELS);

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    return AutomationState.of(bot.batchPreorderEnabled());
  }
}
