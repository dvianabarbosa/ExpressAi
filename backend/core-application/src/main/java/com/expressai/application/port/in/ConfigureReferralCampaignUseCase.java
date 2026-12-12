package com.expressai.application.port.in;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.util.Objects;

/** Saves a bot's referral marketing campaign configuration (the Automations panel). The supplied
 *  {@link ReferralCampaignSettings} is already validated by its constructor. */
public interface ConfigureReferralCampaignUseCase {

  Bot configure(Command command);

  record Command(UserId requesterId, BotId botId, ReferralCampaignSettings settings) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(settings, "settings");
    }
  }
}
