package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.automation.Automation;
import com.expressai.application.automation.AutomationRegistry;
import com.expressai.application.automation.AutomationState;
import com.expressai.application.port.in.ListBotAutomationsUseCase.BotAutomationView;
import com.expressai.application.port.in.ListBotAutomationsUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.domain.automation.AutomationAvailability;
import com.expressai.domain.automation.AutomationCategory;
import com.expressai.domain.automation.AutomationDefinition;
import com.expressai.domain.automation.AutomationTrigger;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The advertise-when-ineligible escape hatch: an automation may opt in to appearing in the catalog
 *  for bots that do NOT hold its capability, so the dashboard can market it behind a lock. The
 *  regression that matters is the negative one — opting in must not reveal the other automations. */
class ListBotAutomationsAdvertisedTest {

  private static final Instant NOW = Instant.parse("2026-08-26T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private Bot bot;

  private static AutomationDefinition definition(String key, boolean advertised) {
    return new AutomationDefinition(
        key,
        key,
        "",
        AutomationCategory.MARKETING,
        BotCategory.GENERAL,
        Optional.of("SOME_CAPABILITY"),
        AutomationAvailability.ON_DEMAND,
        AutomationTrigger.SCHEDULED,
        List.of(),
        AutomationDefinition.WHATSAPP_ONLY,
        advertised);
  }

  private static Automation automation(AutomationDefinition definition) {
    return new Automation() {
      @Override
      public AutomationDefinition definition() {
        return definition;
      }

      @Override
      public AutomationState read(Bot bot) {
        return new AutomationState(false, Map.of());
      }
    };
  }

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    bot = Bot.create(BOT_ID, OWNER, "Bot", "personality", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  /** A real registry over one stub automation — the registry is a plain indexer, and mocking the
   *  Automation interface is not worth the ceremony. */
  private ListBotAutomationsService serviceWith(AutomationDefinition definition) {
    return new ListBotAutomationsService(bots, new AutomationRegistry(List.of(automation(definition))));
  }

  @Test
  void an_advertised_automation_appears_locked_for_a_bot_without_the_capability() {
    List<BotAutomationView> views =
        serviceWith(definition("advertised", true)).list(new Command(OWNER, BOT_ID));

    assertThat(views).hasSize(1);
    assertThat(views.get(0).locked()).isTrue();
    assertThat(views.get(0).enabled()).isFalse();
  }

  @Test
  void an_ordinary_gated_automation_stays_hidden_for_a_bot_without_the_capability() {
    // The regression guard: adding the flag must not reveal the ten automations that never opted in.
    assertThat(serviceWith(definition("not-advertised", false)).list(new Command(OWNER, BOT_ID)))
        .isEmpty();
  }

  @Test
  void an_advertised_automation_is_not_locked_once_the_bot_holds_the_capability() {
    bot.setCapabilities(List.of("SOME_CAPABILITY"), NOW);

    List<BotAutomationView> views =
        serviceWith(definition("advertised", true)).list(new Command(OWNER, BOT_ID));

    assertThat(views).hasSize(1);
    assertThat(views.get(0).locked()).isFalse();
  }
}
