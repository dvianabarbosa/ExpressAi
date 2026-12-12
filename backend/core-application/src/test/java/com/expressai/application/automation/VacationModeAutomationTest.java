package com.expressai.application.automation;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VacationModeAutomationTest {

  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final Instant NOW = Instant.parse("2026-06-13T10:00:00Z");

  private final VacationModeAutomation automation = new VacationModeAutomation(command -> null);

  @Test
  void is_ungated_and_offered_to_every_bot_category() {
    assertThat(automation.definition().key()).isEqualTo("vacation-mode");
    assertThat(automation.definition().requiredCapability()).isEmpty();
    assertThat(automation.definition().botCategory()).isEqualTo(BotCategory.GENERAL);
    assertThat(automation.definition().appliesTo(BotCategory.FOOD)).isTrue();
    assertThat(automation.definition().appliesTo(BotCategory.HR)).isTrue();
  }

  @Test
  void declares_the_five_config_fields() {
    assertThat(automation.definition().configSchema())
        .extracting(field -> field.key())
        .containsExactly("enabled", "startDate", "endDate", "timezone", "note");
  }

  @Test
  void reads_an_active_window_off_the_bot() {
    Bot bot = newBot();
    bot.configureVacationMode(
        true, LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 31), "Europe/Madrid",
        "Volvemos el 1 de septiembre", Instant.parse("2026-08-05T08:00:00Z"));

    AutomationState state = automation.read(bot);

    assertThat(state.enabled()).isTrue();
    assertThat(state.config()).containsExactlyInAnyOrderEntriesOf(Map.of(
        "enabled", true,
        "startDate", "2026-08-06",
        "endDate", "2026-08-31",
        "timezone", "Europe/Madrid",
        "note", "Volvemos el 1 de septiembre"));
  }

  @Test
  void reads_null_config_when_no_window_is_set() {
    AutomationState state = automation.read(newBot());

    assertThat(state.enabled()).isFalse();
    assertThat(state.config().get("startDate")).isNull();
    assertThat(state.config().get("endDate")).isNull();
    assertThat(state.config().get("timezone")).isNull();
    assertThat(state.config().get("note")).isNull();
  }

  private Bot newBot() {
    return Bot.create(BOT_ID, OWNER, "Helper", "Friendly", NOW);
  }
}
