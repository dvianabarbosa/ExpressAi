package com.expressai.application.automation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.service.ConfigureOwnerAlertsService;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.enums.OwnerAlertScope;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OwnerActivityAlertsAutomationTest {

  private static final Instant NOW = Instant.parse("2026-09-01T10:00:00Z");

  private final OwnerActivityAlertsAutomation automation =
      new OwnerActivityAlertsAutomation(command -> null);

  @Test
  void isUngatedGeneralOperationsAndEventTriggered() {
    assertThat(automation.definition().key()).isEqualTo("owner-activity-alerts");
    assertThat(automation.definition().requiredCapability()).isEmpty();
    assertThat(automation.definition().botCategory()).isEqualTo(BotCategory.GENERAL);
    assertThat(automation.definition().category()).isEqualTo(AutomationCategory.OPERATIONS);
    assertThat(automation.definition().trigger()).isEqualTo(AutomationTrigger.EVENT);
    assertThat(automation.definition().appliesTo(BotCategory.FOOD)).isTrue();
  }

  @Test
  void declaresEnabledAndScope() {
    assertThat(automation.definition().configSchema())
        .extracting(field -> field.key())
        .containsExactly("enabled", "scope");
  }

  @Test
  void readsTheBotsCurrentValues() {
    Bot bot = Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Ana", "p", NOW);
    bot.configureOwnerAlerts(true, OwnerAlertScope.NEW_ONLY, NOW);

    AutomationState state = automation.read(bot);

    assertThat(state.enabled()).isTrue();
    assertThat(state.config()).containsExactlyInAnyOrderEntriesOf(Map.of(
        "enabled", true, "scope", "NEW_ONLY"));
  }

  /** A partial config save must not turn the feature off: {@code ConfigValues.bool} reads a
   *  missing key as false, so {@code {"scope": …}} alone used to disable alerts. */
  @Test
  void applyingOnlyTheScopeKeepsAlertsEnabled() {
    Bot bot = Bot.create(BotId.of("b-1"), UserId.of("u-1"), "Ana", "p", NOW);
    bot.configureOwnerAlerts(true, OwnerAlertScope.ALL, NOW);
    BotRepository repo = org.mockito.Mockito.mock(BotRepository.class);
    org.mockito.Mockito.when(repo.findById(BotId.of("b-1")))
        .thenReturn(java.util.Optional.of(bot));
    org.mockito.Mockito.when(repo.save(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(inv -> inv.getArgument(0));
    OwnerActivityAlertsAutomation withRealService =
        new OwnerActivityAlertsAutomation(new ConfigureOwnerAlertsService(repo, () -> NOW));

    Bot saved = withRealService.apply(
        UserId.of("u-1"), BotId.of("b-1"), Map.of("scope", "NEW_ONLY"));

    assertThat(saved.ownerAlertsEnabled()).isTrue();
    assertThat(saved.ownerAlertsScope()).isEqualTo(OwnerAlertScope.NEW_ONLY);
  }
}
