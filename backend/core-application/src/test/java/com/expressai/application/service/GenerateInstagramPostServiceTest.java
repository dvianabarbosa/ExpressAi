package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GenerateInstagramPostUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The request thread's half of a generation: guards, the {@code GENERATING} row, and the
 *  hand-off. Everything the model and the renderer do afterwards is
 *  {@link InstagramGenerationWorkerTest}'s subject. */
class GenerateInstagramPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramCreativeGateway creative;
  private InstagramCreativeRenderer renderer;
  private ObjectStorageGateway storage;
  private ImageGenerationGateway images;
  private IdGenerator ids;
  private UserRepository users;
  private InstagramLabQuotas quotas;
  private ExecutorFake executorFake;
  private GenerateInstagramPostService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    creative = mock(InstagramCreativeGateway.class);
    renderer = mock(InstagramCreativeRenderer.class);
    storage = mock(ObjectStorageGateway.class);
    images = mock(ImageGenerationGateway.class);
    ids = mock(IdGenerator.class);
    users = mock(UserRepository.class);
    // A real instance, not a mock: Mockito's inline mock maker cannot instrument concrete
    // classes on this JDK, and InstagramLabQuotas has no behaviour worth mocking anyway — its
    // constructor accepts the quota numbers directly (FREE 10 / STARTER 60 / PRO 200 / CUSTOM
    // unlimited), matching the shipped defaults.
    quotas = new InstagramLabQuotas(10, 60, 200, -1);
    Clock clock = () -> NOW;
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(ids.newId()).thenReturn("p_1");
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(posts.countCreatedSince(any(), any())).thenReturn(0);
    when(posts.findRecentPublished(any(), anyInt())).thenReturn(List.of());
    // Default: a FREE-plan owner nowhere near their quota, so the guard tests that know nothing
    // about quotas keep exercising the daily cap and the hand-off unchanged.
    when(users.findById(OWNER)).thenReturn(Optional.of(userWithPlan(AccountPlan.FREE)));
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(0);
    executorFake = new ExecutorFake();
    // A real worker wired to the same mocks: it is concrete (unmockable on this JDK) and never
    // runs here anyway — the executor fake records the submission instead of executing it, which
    // is precisely the property under test.
    InstagramGenerationWorker worker = new InstagramGenerationWorker(
        bots, posts, creative, renderer, images, storage,
        new com.expressai.application.service.support.BotKnowledgeLoader(
            mock(com.expressai.application.port.out.BotAssetRepository.class),
            mock(com.expressai.application.port.out.BotDocumentStorageGateway.class)),
        new AiDesignTextRepairService(images), clock);
    service = new GenerateInstagramPostService(
        bots, posts, clock, ids, users, quotas, 20, worker, executorFake);
  }

  /** A bot provisioned with the capability, with a connected Instagram account. */
  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private static User userWithPlan(AccountPlan plan) {
    return User.rehydrate(
        OWNER, Email.of("owner@casaejemplo.test"), "Owner", "hash", NOW, NOW, NOW, plan);
  }

  private Bot botWithoutCapability() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private Bot botWithCapabilityButNoInstagram() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  @Test
  void generateReturnsAGeneratingRowImmediatelyAndSubmitsTheWorker() {
    InstagramPost row = service.generate(new Command(OWNER, BOT_ID, "nota", true));

    assertThat(row.status()).isEqualTo(InstagramPostStatus.GENERATING);
    assertThat(row.slides()).isEmpty();
    assertThat(row.carouselRequested()).isTrue();
    assertThat(row.ownerNote()).contains("nota");
    verify(posts).save(any());
    // Nothing expensive happens on the request thread: no model call, no Chromium, no bucket.
    verifyNoInteractions(creative, renderer, storage, images);
    assertThat(executorFake.submitted()).isEqualTo(1);
  }

  @Test
  void theOwnersDesignNoteReachesTheGeneratingRowSoARetryRegeneratesFromIt() {
    InstagramPost row = service.generate(new Command(
        OWNER, BOT_ID, "nota", "minimalista, fondo negro", true, DesignMode.AI));

    assertThat(row.designNote()).contains("minimalista, fondo negro");
  }

  @Test
  void anAiDesignWithoutGeminiIsRefusedBeforeAnyRowAndTemplateDesignsStillRun() {
    service.setSpendGuard(new com.expressai.application.spend.SpendGuard() {
      @Override public boolean platformCapReached(String botId) { return true; }
      @Override public boolean canSpend(String botId, com.expressai.domain.enums.AiProvider p) {
        return p == com.expressai.domain.enums.AiProvider.ANTHROPIC;
      }
    });

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.generate(
            new Command(OWNER, BOT_ID, "nota", true, DesignMode.AI)))
        .isInstanceOfSatisfying(com.expressai.application.spend.SpendCapReachedException.class,
            e -> assertThat(e.provider()).isEqualTo(com.expressai.domain.enums.AiProvider.GEMINI));
    verifyNoInteractions(images);
    verify(posts, org.mockito.Mockito.never()).save(any());

    InstagramPost row = service.generate(new Command(OWNER, BOT_ID, "nota", true, DesignMode.TEMPLATE));
    assertThat(row.status()).isEqualTo(InstagramPostStatus.GENERATING);
  }

  @Test
  void anAccountOverTheAllowanceWithoutAnAnthropicKeyIsRefused() {
    service.setSpendGuard(botId -> true);

    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> service.generate(new Command(OWNER, BOT_ID, "nota", true)))
        .isInstanceOf(com.expressai.application.spend.SpendCapReachedException.class);
  }

  @Test
  void theDesignModeReachesTheGeneratingRow() {
    InstagramPost row = service.generate(new Command(OWNER, BOT_ID, "nota", true, DesignMode.AI));

    assertThat(row.designMode()).isEqualTo(DesignMode.AI);
    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(saved.capture());
    assertThat(saved.getValue().designMode()).isEqualTo(DesignMode.AI);
  }

  @Test
  void aCommandWithoutADesignModeDefaultsToTemplate() {
    InstagramPost row = service.generate(new Command(OWNER, BOT_ID, "nota", true));

    assertThat(row.designMode()).isEqualTo(DesignMode.TEMPLATE);
  }

  @Test
  void aSingleGenerationIsSubmittedTheSameWayButCarriesNoCarouselIntent() {
    InstagramPost row = service.generate(new Command(OWNER, BOT_ID, "nota", false));

    assertThat(row.status()).isEqualTo(InstagramPostStatus.GENERATING);
    assertThat(row.carouselRequested()).isFalse();
    assertThat(executorFake.submitted()).isEqualTo(1);
  }

  @Test
  void a_bot_without_the_capability_is_refused() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithoutCapability()));

    assertThatThrownBy(() -> service.generate(new Command(OWNER, BOT_ID, null)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void a_bot_with_no_connected_instagram_account_is_refused_before_any_row_exists() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithCapabilityButNoInstagram()));

    assertThatThrownBy(() -> service.generate(new Command(OWNER, BOT_ID, null)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("instagram");
    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void aFreeAccountAtItsMonthlyQuotaIsRefusedBeforeAnyRowExists() {
    when(posts.countCreatedByOwnerSince(any(), any())).thenReturn(10);

    assertThatThrownBy(() -> service.generate(new Command(OWNER, BOT_ID, null)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("FREE")
        .hasMessageContaining("10")
        .hasMessageContaining("resets on the 1st (UTC)");
    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void aCustomPlanIsNeverCounted() {
    when(users.findById(OWNER)).thenReturn(Optional.of(userWithPlan(AccountPlan.CUSTOM)));

    service.generate(new Command(OWNER, BOT_ID, null));

    verify(posts, never()).countCreatedByOwnerSince(any(), any());
  }

  @Test
  void monthStartIsUtcFirstOfMonth() {
    assertThat(InstagramLabQuotas.monthStartUtc(Instant.parse("2026-08-27T23:59:00Z")))
        .isEqualTo(Instant.parse("2026-08-01T00:00:00Z"));
  }

  @Test
  void the_daily_cap_refuses_the_twenty_first_generation_before_any_row_exists() {
    when(posts.countCreatedSince(any(), any())).thenReturn(20);

    assertThatThrownBy(() -> service.generate(new Command(OWNER, BOT_ID, null)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("20");
    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  /** Records submissions instead of running them: what matters on the request thread is that the
   *  work was handed off, and a direct-executing fake would run the whole pipeline here. */
  private static final class ExecutorFake implements Executor {

    private final List<Runnable> commands = new ArrayList<>();

    @Override
    public void execute(Runnable command) {
      commands.add(command);
    }

    int submitted() {
      return commands.size();
    }
  }
}
