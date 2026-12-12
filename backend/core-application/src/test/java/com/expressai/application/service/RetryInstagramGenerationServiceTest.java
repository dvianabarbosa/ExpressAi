package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RetryInstagramGenerationUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The request thread's half of a retry: guards, the flip back to {@code GENERATING}, and the
 *  hand-off to {@link InstagramGenerationWorker} — mirrors {@link
 *  GenerateInstagramPostServiceTest}'s shape for the same reasons: the worker itself is not
 *  exercised here, only that it was submitted. */
class RetryInstagramGenerationServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-26T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final BotId OTHER_BOT_ID = BotId.of("b_2");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private ExecutorFake executorFake;
  private RetryInstagramGenerationService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    InstagramCreativeGateway creative = mock(InstagramCreativeGateway.class);
    InstagramCreativeRenderer renderer = mock(InstagramCreativeRenderer.class);
    ImageGenerationGateway images = mock(ImageGenerationGateway.class);
    ObjectStorageGateway storage = mock(ObjectStorageGateway.class);
    Clock clock = () -> NOW;
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    executorFake = new ExecutorFake();
    // A real worker, same reasoning as GenerateInstagramPostServiceTest: it is concrete
    // (unmockable on this JDK) and never actually runs here — the executor fake records the
    // submission instead of executing it.
    InstagramGenerationWorker worker = new InstagramGenerationWorker(
        bots, posts, creative, renderer, images, storage,
        new com.expressai.application.service.support.BotKnowledgeLoader(
            mock(com.expressai.application.port.out.BotAssetRepository.class),
            mock(com.expressai.application.port.out.BotDocumentStorageGateway.class)),
        new AiDesignTextRepairService(images), clock);
    service = new RetryInstagramGenerationService(bots, posts, clock, worker, executorFake);
  }

  private Bot ownedBot(BotId botId) {
    Bot bot = Bot.create(botId, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  /** createdAt (and so the original generationStartedAt) is well before the sweeper's timeout —
   *  the common case: a FAILED row usually sits for a while before the owner notices and retries
   *  it, which is exactly the scenario markRetrying's generationStartedAt refresh has to survive. */
  private InstagramPost failedEmptyPost() {
    InstagramPost post = InstagramPost.generating(
        POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW.minusSeconds(3600));
    post.markGenerationFailed("gemini died");
    return post;
  }

  private InstagramPost failedWithSlidesPost() {
    InstagramPost post = InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            "instagram-lab/b_1/p_1-s1-1.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
    post.markPublishing();
    post.markFailed("Meta rejected the media");
    return post;
  }

  @Test
  void retryFlipsAFailedEmptyRowBackToGeneratingAndResubmits() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failedEmptyPost()));

    InstagramPost result = service.retry(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.GENERATING);
    assertThat(result.failureReason()).isEmpty();
    // The sweeper's clock must be refreshed to the retry's now — not still reading the original
    // (much older) createdAt/generationStartedAt — or the very next sweep tick could fail this
    // freshly resubmitted worker out while it is still legitimately running.
    assertThat(result.generationStartedAt()).contains(NOW);
    verify(posts).save(any());
    assertThat(executorFake.submitted()).isEqualTo(1);
  }

  @Test
  void aFailedRowWithSlidesIsRefused() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failedWithSlidesPost()));

    assertThatThrownBy(() -> service.retry(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Publish");

    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void aNonFailedRowIsRefused() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() -> service.retry(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GENERATING");

    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void a_post_belonging_to_another_bot_is_refused_without_retrying() {
    when(bots.findById(OTHER_BOT_ID)).thenReturn(Optional.of(ownedBot(OTHER_BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failedEmptyPost()));

    assertThatThrownBy(() -> service.retry(new Command(OWNER, OTHER_BOT_ID, POST_ID)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not belong to bot");

    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void retrying_on_a_bot_the_requester_does_not_own_is_refused() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u_someone_else"), "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.retry(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(BotOwnershipException.class);

    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  @Test
  void retrying_on_a_bot_without_the_capability_is_refused() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.retry(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(CapabilityNotProvisionedException.class);

    verify(posts, never()).save(any());
    assertThat(executorFake.submitted()).isZero();
  }

  /** Records submissions instead of running them — see {@link
   *  GenerateInstagramPostServiceTest}'s identical fake for why. */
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
