package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

import com.expressai.application.automation.AutomationRegistry;
import com.expressai.application.automation.DailyReminderAutomation;
import com.expressai.application.automation.OrderCutoffAutomation;
import com.expressai.application.automation.ReferralCampaignAutomation;
import com.expressai.application.port.in.ConfigureAutomationUseCase.Command;
import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConfigureAutomationServiceTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  @Mock private ConfigureOrderCutoffUseCase configureOrderCutoff;
  @Mock private ConfigureReferralCampaignUseCase configureReferralCampaign;

  private ConfigureAutomationService service;

  @BeforeEach
  void setUp() {
    AutomationRegistry registry = new AutomationRegistry(List.of(
        new OrderCutoffAutomation(configureOrderCutoff),
        new ReferralCampaignAutomation(configureReferralCampaign),
        new DailyReminderAutomation()));
    service = new ConfigureAutomationService(registry);
  }

  @Test
  void dispatchesOrderCutoffWithCoercedValues() {
    Map<String, Object> values = Map.of(
        "enabled", true, "hour", 14, "minute", 0, "timezone", "Europe/Madrid");

    service.configure(new Command(OWNER, BOT_ID, "order-cutoff", values));

    ArgumentCaptor<ConfigureOrderCutoffUseCase.Command> captor =
        ArgumentCaptor.forClass(ConfigureOrderCutoffUseCase.Command.class);
    verify(configureOrderCutoff).configure(captor.capture());
    ConfigureOrderCutoffUseCase.Command cmd = captor.getValue();
    assertThat(cmd.requesterId()).isEqualTo(OWNER);
    assertThat(cmd.botId()).isEqualTo(BOT_ID);
    assertThat(cmd.enabled()).isTrue();
    assertThat(cmd.hour()).isEqualTo(14);
    assertThat(cmd.minute()).isZero();
    assertThat(cmd.timezone()).isEqualTo("Europe/Madrid");
  }

  @Test
  void coercesStringNumbersAndTolueratesNullsWhenDisabling() {
    Map<String, Object> values = new HashMap<>();
    values.put("enabled", false);
    values.put("hour", "9");      // submitted as a string
    values.put("minute", null);   // cleared
    values.put("timezone", "  "); // blank -> null

    service.configure(new Command(OWNER, BOT_ID, "order-cutoff", values));

    ArgumentCaptor<ConfigureOrderCutoffUseCase.Command> captor =
        ArgumentCaptor.forClass(ConfigureOrderCutoffUseCase.Command.class);
    verify(configureOrderCutoff).configure(captor.capture());
    ConfigureOrderCutoffUseCase.Command cmd = captor.getValue();
    assertThat(cmd.enabled()).isFalse();
    assertThat(cmd.hour()).isEqualTo(9);
    assertThat(cmd.minute()).isNull();
    assertThat(cmd.timezone()).isNull();
  }

  @Test
  void dispatchesReferralCampaignBuildingSettings() {
    Map<String, Object> values = new HashMap<>();
    values.put("enabled", true);
    values.put("refereeDiscountPercent", 15);
    values.put("referrerRewardPercent", 10);
    values.put("referrerRewardCapPerMonth", 0);
    values.put("maxNewReferralsPerDay", 25);
    values.put("referrerRewardTemplate", "referral_reward");
    values.put("reminderMilestoneEnabled", true);
    values.put("reminderMilestoneSize", 10);
    values.put("milestoneRewardLabel", "Free Monday menu");
    values.put("milestoneRequiredPhonePrefix", "+34");
    values.put("milestoneRewardTemplate", "monday_menu_reward");

    service.configure(new Command(OWNER, BOT_ID, "referral-campaign", values));

    ArgumentCaptor<ConfigureReferralCampaignUseCase.Command> captor =
        ArgumentCaptor.forClass(ConfigureReferralCampaignUseCase.Command.class);
    verify(configureReferralCampaign).configure(captor.capture());
    ReferralCampaignSettings s = captor.getValue().settings();
    assertThat(s.enabled()).isTrue();
    assertThat(s.refereeDiscountPercent()).isEqualTo(15);
    assertThat(s.referrerRewardCapPerMonth()).isZero();
    assertThat(s.reminderMilestoneEnabled()).isTrue();
    assertThat(s.milestoneRequiredPhonePrefix()).isEqualTo("+34");
  }

  @Test
  void rejectsAutomationWithoutGenericConfig() {
    assertThatThrownBy(() ->
        service.configure(new Command(OWNER, BOT_ID, "daily-reminder", Map.of("enabled", true))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
