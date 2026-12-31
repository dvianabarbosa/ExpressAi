package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.CreateBotUseCase;
import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.in.UpdateBotSettingsUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.plan.PlanResolver;
import com.expressai.application.port.out.SubscriptionRepository;
import com.expressai.application.port.out.WabaAppSubscriptionGateway;
import com.expressai.domain.enums.Plan;
import com.expressai.application.product.ProductFlavorPolicy;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.BotCategory;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The HR flavor's contract: every bot carries the platform HR prompt and category, and the
 *  owner cannot change either — which is what makes the prompt effectively hardcoded, since
 *  creation and settings-update are the only two writers of {@code bots.personality}. */
@ExtendWith(MockitoExtension.class)
class HrFlavorBotLifecycleTest {

  private static final Instant NOW = Instant.parse("2026-07-02T12:00:00Z");
  private static final UserId OWNER = UserId.of("user-1");
  private static final ProductFlavorPolicy HR = new ProductFlavorPolicy("HR");

  @Mock private BotRepository bots;
  @Mock private InstructionVersionRepository versions;
  @Mock private IntegrationRepository integrations;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;
  @Mock private SubscriptionRepository subscriptions;
  @Mock private RefreshWebsiteKnowledgeUseCase websiteKnowledge;
  @Mock private WabaAppSubscriptionGateway wabaSubscription;

  private CreateBotService createService;
  private UpdateBotSettingsService updateService;

  @BeforeEach
  void setUp() {
    createService =
        new CreateBotService(
            bots,
            integrations,
            ids,
            clock,
            PlanResolver.of(subscriptions, Plan.FREE),
            HR,
            (bot, channel) -> {}, OwnerFixtures.OFF, null);
    updateService = new UpdateBotSettingsService(bots, clock, HR, websiteKnowledge, wabaSubscription, org.mockito.Mockito.mock(com.expressai.application.port.out.WabaPhoneNumberDirectory.class),
        versions, () -> "v1", (id, change) -> change.get());
  }

  private void primeCreate() {
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("bot-1", "int-1", "int-2");
    lenient().when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));
    lenient().when(bots.saveDraft(any(), any())).thenAnswer(inv -> {
      inv.<Runnable>getArgument(1).run();
      return inv.getArgument(0);
    });
    lenient()
        .when(integrations.save(any(Integration.class)))
        .thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void createStampsFixedHrPromptCategoryAndCapabilities() {
    primeCreate();

    Bot bot =
        createService.create(
            new CreateBotUseCase.Command(
                OWNER, "Acme Corp", "owner-typed personality", null,
                "PHONE_NUMBER_ID_123", "+15551234567"));

    assertThat(bot.personality()).contains("HR assistant for Acme Corp");
    assertThat(bot.personality()).doesNotContain("owner-typed personality");
    assertThat(bot.category()).isEqualTo(BotCategory.HR);
    assertThat(bot.capabilities()).containsExactly("SURVEYS");
  }

  @Test
  void createDraftStampsFixedHrPromptToo() {
    primeCreate();

    Bot bot =
        createService.createDraft(
            new CreateBotUseCase.DraftCommand(OWNER, "Acme Corp", "placeholder", null));

    assertThat(bot.personality()).contains("HR assistant for Acme Corp");
    assertThat(bot.category()).isEqualTo(BotCategory.HR);
  }

  @Test
  void updateDropsPersonalityAndCategoryPatchesButAppliesTheRest() {
    Bot existing = Bot.create(BotId.of("bot-1"), OWNER, "Acme Corp", "HR prompt", NOW);
    existing.setCategory(BotCategory.HR, NOW);
    when(clock.now()).thenReturn(NOW);
    when(bots.findById(BotId.of("bot-1"))).thenReturn(Optional.of(existing));
    when(bots.save(any(Bot.class))).thenAnswer(inv -> inv.getArgument(0));

    Bot updated =
        updateService.update(
            new Command(OWNER, BotId.of("bot-1"))
                .name("New Name")
                .personality("jailbreak attempt")
                .category(BotCategory.FOOD));

    assertThat(updated.name()).isEqualTo("New Name");
    assertThat(updated.personality()).isEqualTo("HR prompt");
    assertThat(updated.category()).isEqualTo(BotCategory.HR);
  }
}
