package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.expressai.application.automation.AutomationKeys;
import com.expressai.application.automation.AutomationRegistry;
import com.expressai.application.automation.BatchPreorderAutomation;
import com.expressai.application.automation.DailyReminderAutomation;
import com.expressai.application.automation.OperatingHoursAutomation;
import com.expressai.application.automation.OrderCutoffAutomation;
import com.expressai.application.automation.ReferralCampaignAutomation;
import com.expressai.application.port.in.ConfigureOrderCutoffUseCase;
import com.expressai.application.port.in.ConfigureReferralCampaignUseCase;
import com.expressai.application.port.in.ListBotAutomationsUseCase.BotAutomationView;
import com.expressai.application.port.in.ListBotAutomationsUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.ReferralCampaignSettings;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ListBotAutomationsServiceTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final UserId STRANGER = UserId.of("u_2");
  private static final Instant NOW = Instant.parse("2026-06-13T10:00:00Z");

  @Mock private BotRepository bots;
  @Mock private ConfigureOrderCutoffUseCase configureOrderCutoff;
  @Mock private ConfigureReferralCampaignUseCase configureReferralCampaign;

  private ListBotAutomationsService service;

  @BeforeEach
  void setUp() {
    AutomationRegistry registry = new AutomationRegistry(List.of(
        new DailyReminderAutomation(),
        new OperatingHoursAutomation(),
        new ReferralCampaignAutomation(configureReferralCampaign),
        new OrderCutoffAutomation(configureOrderCutoff),
        new BatchPreorderAutomation()));
    service = new ListBotAutomationsService(bots, registry);
  }

  private Bot bot() {
    return Bot.create(BOT_ID, OWNER, "Helper", "Friendly", NOW);
  }

  private List<String> keys(List<BotAutomationView> views) {
    return views.stream().map(v -> v.definition().key()).toList();
  }

  @Test
  void generalistBotSeesOnlyGeneralistAutomations() {
    // A GENERAL-category bot with no capabilities sees only generalist automations — operating
    // hours and reminders — not the food-typed order cutoff / batch preorder / referral.
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    List<BotAutomationView> views = service.list(new Command(OWNER, BOT_ID));

    assertThat(keys(views)).containsExactlyInAnyOrder(
        AutomationKeys.OPERATING_HOURS, AutomationKeys.DAILY_REMINDER);
  }

  @Test
  void hrBotDoesNotSeeFoodAutomations() {
    Bot bot = bot();
    bot.setCategory(BotCategory.HR, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    List<BotAutomationView> views = service.list(new Command(OWNER, BOT_ID));

    assertThat(keys(views)).containsExactlyInAnyOrder(
        AutomationKeys.OPERATING_HOURS, AutomationKeys.DAILY_REMINDER);
    assertThat(keys(views)).doesNotContain(AutomationKeys.ORDER_CUTOFF);
  }

  @Test
  void hairdresserBotDoesNotSeeFoodAutomations() {
    Bot bot = bot();
    bot.setCategory(BotCategory.HAIRDRESSER, NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    List<BotAutomationView> views = service.list(new Command(OWNER, BOT_ID));

    assertThat(keys(views)).containsExactlyInAnyOrder(
        AutomationKeys.OPERATING_HOURS, AutomationKeys.DAILY_REMINDER);
    assertThat(keys(views)).doesNotContain(
        AutomationKeys.ORDER_CUTOFF,
        AutomationKeys.BATCH_PREORDER,
        AutomationKeys.REFERRAL_CAMPAIGN);
  }

  @Test
  void foodAndReferralBotSeesEveryAutomation() {
    Bot bot = bot();
    bot.setCategory(BotCategory.FOOD, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_FOOD_ORDERING, Bot.CAPABILITY_REFERRAL), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    List<BotAutomationView> views = service.list(new Command(OWNER, BOT_ID));

    assertThat(keys(views)).containsExactlyInAnyOrder(
        AutomationKeys.DAILY_REMINDER,
        AutomationKeys.OPERATING_HOURS,
        AutomationKeys.REFERRAL_CAMPAIGN,
        AutomationKeys.ORDER_CUTOFF,
        AutomationKeys.BATCH_PREORDER);
  }

  @Test
  void enabledStateReflectsBotConfiguration() {
    Bot bot = bot();
    bot.setCategory(BotCategory.FOOD, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_FOOD_ORDERING, Bot.CAPABILITY_REFERRAL), NOW);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", NOW);
    bot.configureReferralCampaign(
        new ReferralCampaignSettings(
            true, 10, 10, 10, 25, "referral_reward", true, 10, "label", "+34", "tpl"),
        NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    List<BotAutomationView> views = service.list(new Command(OWNER, BOT_ID));

    assertThat(enabled(views, AutomationKeys.ORDER_CUTOFF)).isTrue();
    assertThat(enabled(views, AutomationKeys.REFERRAL_CAMPAIGN)).isTrue();
    assertThat(enabled(views, AutomationKeys.BATCH_PREORDER)).isFalse();
    assertThat(enabled(views, AutomationKeys.DAILY_REMINDER)).isFalse();
  }

  @Test
  void orderCutoffExposesItsConfigValues() {
    Bot bot = bot();
    bot.setCategory(BotCategory.FOOD, NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_FOOD_ORDERING), NOW);
    bot.configureOrderCutoff(true, 14, 30, "Europe/Madrid", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    Map<String, Object> config = config(service.list(new Command(OWNER, BOT_ID)));

    assertThat(config).containsEntry("enabled", true)
        .containsEntry("hour", 14)
        .containsEntry("minute", 30)
        .containsEntry("timezone", "Europe/Madrid");
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.list(new Command(STRANGER, BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }

  @Test
  void rejectsUnknownBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.list(new Command(OWNER, BOT_ID)))
        .isInstanceOf(BotNotFoundException.class);
  }

  private boolean enabled(List<BotAutomationView> views, String key) {
    return view(views, key).enabled();
  }

  private Map<String, Object> config(List<BotAutomationView> views) {
    return view(views, AutomationKeys.ORDER_CUTOFF).config();
  }

  private BotAutomationView view(List<BotAutomationView> views, String key) {
    return views.stream()
        .filter(v -> v.definition().key().equals(key))
        .findFirst()
        .orElseThrow();
  }
}
