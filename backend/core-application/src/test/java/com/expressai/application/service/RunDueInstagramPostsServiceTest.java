package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.PublishInstagramPostUseCase;
import com.expressai.application.port.in.RunDueInstagramPostsUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Exercises the REAL {@link PublishInstagramLabPostService} (not a mock) as the collaborator
 *  that actually reaches Meta: {@code publishClaimed} is where the presigned URL is minted, and a
 *  mocked-away collaborator would make the presign-timing test below vacuous. Assertions instead
 *  land on {@code publishService}'s own collaborators — {@link ObjectStorageGateway} and {@link
 *  PublishInstagramPostUseCase} — which proves the whole real path fired, not just that some
 *  method was invoked on a test double. */
class RunDueInstagramPostsServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private InstagramPostRepository posts;
  private BotRepository bots;
  private PublishInstagramPostUseCase publishToInstagram;
  private ObjectStorageGateway storage;
  private Instant currentTime;
  private RunDueInstagramPostsService service;
  private InstagramPost duePost;

  @BeforeEach
  void setUp() {
    posts = mock(InstagramPostRepository.class);
    bots = mock(BotRepository.class);
    publishToInstagram = mock(PublishInstagramPostUseCase.class);
    storage = mock(ObjectStorageGateway.class);
    currentTime = NOW;
    Clock clock = () -> currentTime;
    PublishInstagramLabPostService publishService =
        new PublishInstagramLabPostService(bots, posts, publishToInstagram, storage, clock, 15);
    service = new RunDueInstagramPostsService(posts, bots, publishService, clock, 25, 10);

    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot(BOT_ID)));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(publishToInstagram.publish(any())).thenReturn("ig_media_1");
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p.jpg");
    // Every test that doesn't care about the sweeper gets an empty stuck-row list, so the
    // sweep is a true no-op rather than an NPE on a stubbed default.
    when(posts.findStuckGenerating(any(), anyInt())).thenReturn(List.of());

    duePost = scheduledPost(POST_ID, BOT_ID, "p_1");
  }

  private Bot connectedBot(BotId botId) {
    Bot bot = Bot.create(botId, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private InstagramPost scheduledPost(InstagramPostId id, BotId botId, String suffix) {
    return InstagramPost.rehydrate(
        id, botId, "signal-green",
        List.of(new InstagramPost.Slide("offer-card", Map.of("headline", "Postre nuevo"),
            "instagram-lab/" + botId.value() + "/" + suffix + "-1.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null,
        InstagramPostStatus.SCHEDULED, null, NOW.minusSeconds(60), "Europe/Madrid",
        null, null, null, NOW.minusSeconds(3600), false, DesignMode.TEMPLATE);
  }

  @Test
  void a_due_post_is_claimed_once_and_published_once() {
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);

    Result result = service.run();

    verify(posts, times(1)).claimForPublishing(POST_ID);
    verify(publishToInstagram, times(1)).publish(any());
    assertThat(result.considered()).isEqualTo(1);
    assertThat(result.published()).isEqualTo(1);
    assertThat(result.failed()).isZero();
  }

  @Test
  void a_post_another_tick_already_claimed_is_skipped_entirely() {
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost));
    when(posts.claimForPublishing(POST_ID)).thenReturn(false);

    Result result = service.run();

    // Meaningful only because the sibling test above proves a WON claim does reach Meta.
    verify(publishToInstagram, never()).publish(any());
    verify(storage, never()).presignGet(any(), any());
    assertThat(result.considered()).isEqualTo(1);
    assertThat(result.published()).isZero();
    assertThat(result.failed()).isZero();
  }

  @Test
  void the_presigned_url_is_minted_during_the_run_and_not_at_schedule_time() {
    // Schedule the post at NOW; advance the clock a week; run the tick.
    InstagramPost post = InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card", Map.of("headline", "Postre nuevo"),
            "instagram-lab/b_1/p_1-1.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
    post.schedule(NOW.plusSeconds(3600), "Europe/Madrid", NOW);
    currentTime = NOW.plus(Duration.ofDays(7));

    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(post));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);

    verify(storage, never()).presignGet(any(), any()); // before run()

    service.run();

    // A URL minted when the owner hit Schedule would have expired long before this fired — the
    // presign must happen here, inside run(), and exactly once.
    verify(storage, times(1)).presignGet(eq("instagram-lab/b_1/p_1-1.jpg"), any());
  }

  @Test
  void a_due_multi_slide_post_presigns_all_three_slides_during_the_tick_and_none_before() {
    // Extends the presign-at-publish-not-at-schedule proof above to a carousel: every slide's
    // presigned URL must be minted inside run(), never earlier, and one per slide.
    InstagramPost post = InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 1"), "instagram-lab/b_1/p_1-1.jpg", false),
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 2"), "instagram-lab/b_1/p_1-2.jpg", false),
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 3"), "instagram-lab/b_1/p_1-3.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
    post.schedule(NOW.plusSeconds(3600), "Europe/Madrid", NOW);
    currentTime = NOW.plus(Duration.ofDays(7));

    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(post));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);

    verify(storage, never()).presignGet(any(), any()); // before run()

    service.run();

    verify(storage, times(1)).presignGet(eq("instagram-lab/b_1/p_1-1.jpg"), any());
    verify(storage, times(1)).presignGet(eq("instagram-lab/b_1/p_1-2.jpg"), any());
    verify(storage, times(1)).presignGet(eq("instagram-lab/b_1/p_1-3.jpg"), any());
  }

  @Test
  void a_due_post_on_a_disconnected_bot_fails_without_retrying_forever() {
    Bot disconnected = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    disconnected.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(disconnected));
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);

    Result result = service.run();

    verify(publishToInstagram, never()).publish(any());
    assertThat(result.failed()).isEqualTo(1);
    assertThat(result.published()).isZero();

    ArgumentCaptor<InstagramPost> captor = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(captor.capture());
    assertThat(captor.getValue().status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(captor.getValue().failureReason()).isPresent();
    assertThat(captor.getValue().failureReason().get()).contains("connected");
  }

  @Test
  void one_failing_post_does_not_stop_the_rest_of_the_tick() {
    BotId botB = BotId.of("b_2");
    InstagramPostId postIdB = InstagramPostId.of("p_2");
    InstagramPost postB = scheduledPost(postIdB, botB, "p_2");

    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost, postB));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);
    when(posts.claimForPublishing(postIdB)).thenReturn(true);
    // The first post's bot lookup blows up; the second bot resolves normally.
    when(bots.findById(BOT_ID)).thenThrow(new RuntimeException("bot lookup failed"));
    when(bots.findById(botB)).thenReturn(Optional.of(connectedBot(botB)));

    Result result = service.run();

    assertThat(result.considered()).isEqualTo(2);
    assertThat(result.failed()).isEqualTo(1);
    assertThat(result.published()).isEqualTo(1);
    verify(publishToInstagram, times(1)).publish(any());
  }

  @Test
  void a_scheduled_run_never_persists_a_presigned_url_in_the_failure_reason() {
    // The scheduler's own catch-all persists ex.getMessage() straight into failure_reason, where
    // it sits in Postgres and paints itself on the dashboard. A Spring I/O error carries the
    // whole request URI — presigned image_url and X-Amz-Signature included.
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);
    when(bots.findById(BOT_ID)).thenThrow(new RuntimeException(
        "I/O error on POST request for \"https://graph.instagram.com/v23.0/me/media"
            + "?image_url=https%3A%2F%2Fbucket.s3.amazonaws.com%2Fk.jpg%3FX-Amz-Signature%3Ddead"
            + "\": Connection reset"));

    service.run();

    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(saved.capture());
    String reason = saved.getValue().failureReason().orElseThrow();
    assertThat(reason).doesNotContain("X-Amz-Signature").doesNotContain("https://");
    assertThat(reason).contains("Connection reset");
  }

  @Test
  void no_due_posts_is_a_no_op() {
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of());

    Result result = service.run();

    assertThat(result.considered()).isZero();
    assertThat(result.published()).isZero();
    assertThat(result.failed()).isZero();
    assertThat(result.timedOut()).isZero();
    verify(posts, never()).claimForPublishing(any());
    verify(publishToInstagram, never()).publish(any());
  }

  @Test
  void stuckGeneratingRowsAreFailedByTheTick() {
    // No due posts this tick — isolates the sweeper from the publishing loop above it.
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of());
    InstagramPostId stuckId = InstagramPostId.of("p_stuck");
    InstagramPost stuck = InstagramPost.generating(stuckId, BOT_ID, "nota", false,
        DesignMode.TEMPLATE, NOW.minusSeconds(3600));
    when(posts.findStuckGenerating(any(), anyInt())).thenReturn(List.of(stuck));

    Result result = service.run();

    assertThat(result.timedOut()).isEqualTo(1);
    // Due-post publishing behaviour is untouched by the sweeper running alongside it.
    assertThat(result.considered()).isZero();
    assertThat(result.published()).isZero();
    assertThat(result.failed()).isZero();
    verify(publishToInstagram, never()).publish(any());

    ArgumentCaptor<InstagramPost> captor = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(captor.capture());
    assertThat(captor.getValue().id()).isEqualTo(stuckId);
    assertThat(captor.getValue().status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(captor.getValue().failureReason()).contains("generation timed out");
  }

  @Test
  void theSweeperThresholdIsPassedThroughToTheRepositoryQuery() {
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of());

    service.run();

    // Configured at 10 minutes in setUp(); the query cutoff must be exactly now-minus-threshold.
    verify(posts).findStuckGenerating(eq(NOW.minusSeconds(600)), anyInt());
  }

  @Test
  void aDuePostAndAStuckRowAreBothHandledInTheSameTick() {
    when(posts.findDueScheduled(any(), anyInt())).thenReturn(List.of(duePost));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);
    InstagramPostId stuckId = InstagramPostId.of("p_stuck");
    InstagramPost stuck = InstagramPost.generating(stuckId, BOT_ID, "nota", false,
        DesignMode.TEMPLATE, NOW.minusSeconds(3600));
    when(posts.findStuckGenerating(any(), anyInt())).thenReturn(List.of(stuck));

    Result result = service.run();

    assertThat(result.considered()).isEqualTo(1);
    assertThat(result.published()).isEqualTo(1);
    assertThat(result.timedOut()).isEqualTo(1);
    verify(publishToInstagram, times(1)).publish(any());
  }
}
