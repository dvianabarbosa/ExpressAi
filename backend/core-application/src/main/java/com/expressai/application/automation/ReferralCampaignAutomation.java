package com.expressai.application.automation;

import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.automation.ConfigField;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Rewards customers for referring friends. Gated by the REFERRAL capability. Schema-driven config;
 *  the domain ({@link ReferralCampaignSettings}) keeps the percentage/count validation. */
@Component
public final class ReferralCampaignAutomation implements Automation {

  private static final AutomationDefinition DEFINITION = new AutomationDefinition(
      AutomationKeys.REFERRAL_CAMPAIGN,
      "Referral campaign",
      "Rewards customers for referring friends, with discounts and milestone rewards.",
      AutomationCategory.MARKETING,
      BotCategory.FOOD,
      Optional.of(Bot.CAPABILITY_REFERRAL),
      AutomationAvailability.CATALOG,
      AutomationTrigger.EVENT,
      List.of(
          ConfigField.bool("enabled", "Enabled"),
          ConfigField.integer("refereeDiscountPercent", "Referee discount %", 1, 100),
          ConfigField.integer("referrerRewardPercent", "Referrer reward %", 1, 100),
          ConfigField.integer("referrerRewardCapPerMonth", "Referrer reward cap / month", 0)
              .withHelp("0 = unlimited"),
          ConfigField.integer("maxNewReferralsPerDay", "Max new referrals / day", 0)
              .withHelp("0 = no daily limit"),
          ConfigField.string("referrerRewardTemplate", "Referrer reward template")
              .withHelp("WhatsApp template name, e.g. referral_reward"),
          ConfigField.bool("reminderMilestoneEnabled", "Reminder milestone enabled"),
          ConfigField.integer("reminderMilestoneSize", "Milestone size", 1)
              .withHelp("Referees who must activate the daily reminder to earn the reward"),
          ConfigField.string("milestoneRewardLabel", "Milestone reward label")
              .withHelp("e.g. Free Monday menu"),
          ConfigField.string("milestoneRequiredPhonePrefix", "Required phone prefix")
              .withHelp("e.g. +34 — leave blank for any"),
          ConfigField.string("milestoneRewardTemplate", "Milestone reward template")
              .withHelp("WhatsApp template for outside the 24h window, e.g. monday_menu_reward")));

  private final ConfigureReferralCampaignUseCase configureReferralCampaign;

  public ReferralCampaignAutomation(ConfigureReferralCampaignUseCase configureReferralCampaign) {
    this.configureReferralCampaign =
        Objects.requireNonNull(configureReferralCampaign, "configureReferralCampaign");
  }

  @Override
  public AutomationDefinition definition() {
    return DEFINITION;
  }

  @Override
  public AutomationState read(Bot bot) {
    ReferralCampaignSettings s = bot.referralCampaign();
    Map<String, Object> config = new LinkedHashMap<>();
    config.put("enabled", s.enabled());
    config.put("refereeDiscountPercent", s.refereeDiscountPercent());
    config.put("referrerRewardPercent", s.referrerRewardPercent());
    config.put("referrerRewardCapPerMonth", s.referrerRewardCapPerMonth());
    config.put("maxNewReferralsPerDay", s.maxNewReferralsPerDay());
    config.put("referrerRewardTemplate", s.referrerRewardTemplate());
    config.put("reminderMilestoneEnabled", s.reminderMilestoneEnabled());
    config.put("reminderMilestoneSize", s.reminderMilestoneSize());
    config.put("milestoneRewardLabel", s.milestoneRewardLabel());
    config.put("milestoneRequiredPhonePrefix", s.milestoneRequiredPhonePrefix());
    config.put("milestoneRewardTemplate", s.milestoneRewardTemplate());
    return new AutomationState(s.enabled(), config);
  }

  @Override
  public Bot apply(UserId requester, BotId botId, Map<String, Object> values) {
    return configureReferralCampaign.configure(
        new ConfigureReferralCampaignUseCase.Command(
            requester,
            botId,
            new ReferralCampaignSettings(
                ConfigValues.bool(values, "enabled"),
                ConfigValues.requiredInteger(values, "refereeDiscountPercent"),
                ConfigValues.requiredInteger(values, "referrerRewardPercent"),
                ConfigValues.requiredInteger(values, "referrerRewardCapPerMonth"),
                ConfigValues.requiredInteger(values, "maxNewReferralsPerDay"),
                ConfigValues.string(values, "referrerRewardTemplate"),
                ConfigValues.bool(values, "reminderMilestoneEnabled"),
                ConfigValues.requiredInteger(values, "reminderMilestoneSize"),
                ConfigValues.string(values, "milestoneRewardLabel"),
                ConfigValues.string(values, "milestoneRequiredPhonePrefix"),
                ConfigValues.string(values, "milestoneRewardTemplate"))));
  }
}
