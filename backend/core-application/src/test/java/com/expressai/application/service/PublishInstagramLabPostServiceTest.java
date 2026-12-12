package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.PublishInstagramLabPostUseCase.Command;
import com.expressai.application.port.in.PublishInstagramPostUseCase;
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
import org.mockito.InOrder;

class PublishInstagramLabPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private PublishInstagramPostUseCase publishToInstagram;
  private ObjectStorageGateway storage;
  private PublishInstagramLabPostService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    publishToInstagram = mock(PublishInstagramPostUseCase.class);
    storage = mock(ObjectStorageGateway.class);
    Clock clock = () -> NOW;
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(posts.claimForPublishing(POST_ID)).thenReturn(true);
    when(publishToInstagram.publish(any())).thenReturn("ig_media_1");
    service = new PublishInstagramLabPostService(bots, posts, publishToInstagram, storage, clock, 15);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private InstagramPost draftPost() {
    return InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            "instagram-lab/b_1/p_1-1.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  private InstagramPost multiSlideDraftPost() {
    return InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 1"), "instagram-lab/b_1/p_1-1.jpg", false),
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 2"), "instagram-lab/b_1/p_1-2.jpg", false),
            new InstagramPost.Slide(
                "offer-card", Map.of("headline", "Postre 3"), "instagram-lab/b_1/p_1-3.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  @Test
  void publishing_presigns_the_stored_key_and_passes_that_url_to_meta() {
    when(storage.presignGet(eq("instagram-lab/b_1/p_1-1.jpg"), any()))
        .thenReturn("https://signed.example/p_1-1.jpg");

    service.publish(new Command(OWNER, BOT_ID, POST_ID));

    verify(storage).presignGet("instagram-lab/b_1/p_1-1.jpg", Duration.ofMinutes(15));

    ArgumentCaptor<PublishInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(PublishInstagramPostUseCase.Command.class);
    verify(publishToInstagram).publish(captor.capture());
    assertThat(captor.getValue().imageUrls()).containsExactly("https://signed.example/p_1-1.jpg");
  }

  @Test
  void a_multi_slide_post_presigns_every_slide_at_publish_time_and_publishes_as_carousel() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(multiSlideDraftPost()));
    when(storage.presignGet(eq("instagram-lab/b_1/p_1-1.jpg"), any()))
        .thenReturn("https://signed.example/p_1-1.jpg");
    when(storage.presignGet(eq("instagram-lab/b_1/p_1-2.jpg"), any()))
        .thenReturn("https://signed.example/p_1-2.jpg");
    when(storage.presignGet(eq("instagram-lab/b_1/p_1-3.jpg"), any()))
        .thenReturn("https://signed.example/p_1-3.jpg");

    service.publish(new Command(OWNER, BOT_ID, POST_ID));

    verify(storage).presignGet("instagram-lab/b_1/p_1-1.jpg", Duration.ofMinutes(15));
    verify(storage).presignGet("instagram-lab/b_1/p_1-2.jpg", Duration.ofMinutes(15));
    verify(storage).presignGet("instagram-lab/b_1/p_1-3.jpg", Duration.ofMinutes(15));

    ArgumentCaptor<PublishInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(PublishInstagramPostUseCase.Command.class);
    verify(publishToInstagram).publish(captor.capture());
    assertThat(captor.getValue().imageUrls()).containsExactly(
        "https://signed.example/p_1-1.jpg",
        "https://signed.example/p_1-2.jpg",
        "https://signed.example/p_1-3.jpg");
  }

  @Test
  void a_single_slide_post_still_publishes_with_one_url() {
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");

    service.publish(new Command(OWNER, BOT_ID, POST_ID));

    ArgumentCaptor<PublishInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(PublishInstagramPostUseCase.Command.class);
    verify(publishToInstagram).publish(captor.capture());
    assertThat(captor.getValue().imageUrls()).hasSize(1);
  }

  @Test
  void the_published_caption_carries_the_hashtags() {
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");

    service.publish(new Command(OWNER, BOT_ID, POST_ID));

    ArgumentCaptor<PublishInstagramPostUseCase.Command> captor =
        ArgumentCaptor.forClass(PublishInstagramPostUseCase.Command.class);
    verify(publishToInstagram).publish(captor.capture());
    assertThat(captor.getValue().caption()).endsWith("#benicassim");
  }

  @Test
  void a_successful_publish_records_the_media_id() {
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");
    when(publishToInstagram.publish(any())).thenReturn("ig_media_42");

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.PUBLISHED);
    assertThat(result.igMediaId()).contains("ig_media_42");
    assertThat(result.publishedAt()).contains(NOW);
    verify(posts).save(result);
  }

  @Test
  void a_failure_from_meta_lands_in_FAILED_with_the_reason_kept_verbatim() {
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");
    when(publishToInstagram.publish(any()))
        .thenThrow(new IllegalStateException("(#9007) Media ID is not available"));

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(result.failureReason()).isPresent();
    assertThat(result.failureReason().get()).contains("9007");
    verify(posts).save(result);
  }

  @Test
  void a_presign_failure_lands_in_FAILED_without_rethrowing() {
    // The presigner can throw too (unconfigured, an AWS/network fault) — publishClaimed must
    // swallow that exactly like a Meta failure, not let it escape as a 500.
    when(storage.presignGet(any(), any()))
        .thenThrow(new IllegalStateException("presigner not configured"));

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(result.failureReason()).contains("presigner not configured");
    verify(publishToInstagram, never()).publish(any());
    verify(posts).save(result);
  }

  @Test
  void a_save_failure_after_a_successful_publish_does_not_rethrow() {
    // The final persistence step is unguarded no less than the call to Meta: a database hiccup on
    // the way out must not turn an already-successful publish into an unhandled exception.
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");
    when(publishToInstagram.publish(any())).thenReturn("ig_media_99");
    when(posts.save(any())).thenThrow(new RuntimeException("db connection lost"));

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.PUBLISHED);
    assertThat(result.igMediaId()).contains("ig_media_99");
  }

  @Test
  void a_draft_is_claimed_before_anything_is_sent_to_meta() {
    // The claim is what stops a reload or a second tab putting a second real post on the owner's
    // public feed while the first publish is still polling Meta's media container.
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");

    service.publish(new Command(OWNER, BOT_ID, POST_ID));

    InOrder order = inOrder(posts, publishToInstagram);
    order.verify(posts).claimForPublishing(POST_ID);
    order.verify(publishToInstagram).publish(any());
  }

  @Test
  void a_second_concurrent_publish_of_a_draft_is_refused_and_never_reaches_meta() {
    // The row still reads DRAFT for the whole publish leg, so the losing caller can only be told
    // apart by the claim. It must not double-post.
    when(posts.claimForPublishing(POST_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already being published");

    verify(storage, never()).presignGet(any(), any());
    verify(publishToInstagram, never()).publish(any());
    verify(posts, never()).save(any());
  }

  @Test
  void a_failed_post_is_claimed_on_retry_too() {
    InstagramPost failed = draftPost();
    failed.markFailed("(#9007) Media ID is not available");
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failed));
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    verify(posts).claimForPublishing(POST_ID);
    assertThat(result.status()).isEqualTo(InstagramPostStatus.PUBLISHED);
  }

  @Test
  void a_scheduled_post_still_takes_the_claim_before_publishing() {
    InstagramPost scheduled = draftPost();
    scheduled.schedule(NOW.plusSeconds(3600), "Europe/Madrid", NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(scheduled));
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    verify(posts).claimForPublishing(POST_ID);
    assertThat(result.status()).isEqualTo(InstagramPostStatus.PUBLISHED);
  }

  @Test
  void a_failure_message_carrying_a_presigned_url_is_not_persisted_verbatim() {
    // Spring's ResourceAccessException puts the whole request URI in its message, and that URI
    // carries the presigned image_url — a bearer credential for the object. It must not land in
    // failure_reason, where it would sit in Postgres and paint itself on the dashboard.
    when(storage.presignGet(any(), any())).thenReturn("https://signed.example/p_1-1.jpg");
    when(publishToInstagram.publish(any())).thenThrow(new IllegalStateException(
        "I/O error on POST request for \"https://graph.instagram.com/v23.0/me/media"
            + "?image_url=https%3A%2F%2Fbucket.s3.amazonaws.com%2Fk.jpg%3FX-Amz-Signature%3Ddead"
            + "beef\": Connection reset"));

    InstagramPost result = service.publish(new Command(OWNER, BOT_ID, POST_ID));

    assertThat(result.status()).isEqualTo(InstagramPostStatus.FAILED);
    String reason = result.failureReason().orElseThrow();
    assertThat(reason).doesNotContain("X-Amz-Signature").doesNotContain("https://");
    assertThat(reason).contains("I/O error").contains("Connection reset");
  }

  @Test
  void publishing_an_already_published_post_is_refused() {
    InstagramPost published = draftPost();
    published.markPublished("ig_media_prev", NOW.minusSeconds(3600));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(published));

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class);

    verify(publishToInstagram, never()).publish(any());
    verify(posts, never()).save(any());
    verify(posts, never()).claimForPublishing(any());
  }


  @Test
  void aPostThatNeverFinishedGeneratingCannotBePublished() {
    // A generation that failed before it produced any creative: the row exists, but there is no
    // image behind it, so there is nothing to hand Meta.
    InstagramPost failed =
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    failed.markGenerationFailed("gemini died");
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failed));

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("has not finished generating");

    // Refused before the claim: a row with no image must never enter PUBLISHING.
    verify(posts, never()).claimForPublishing(any());
    verify(publishToInstagram, never()).publish(any());
    verify(posts, never()).save(any());
  }

  @Test
  void aStillGeneratingPostCannotBePublished() {
    when(posts.findById(POST_ID)).thenReturn(
        Optional.of(InstagramPost.generating(
            POST_ID, BOT_ID, "nota", true, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() -> service.publish(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("has not finished generating");

    verify(posts, never()).claimForPublishing(any());
    verify(publishToInstagram, never()).publish(any());
  }
}
