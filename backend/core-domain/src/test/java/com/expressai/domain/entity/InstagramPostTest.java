package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InstagramPostTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");

  private InstagramPost draft() {
    return InstagramPost.draft(
        InstagramPostId.of("p_1"),
        BotId.of("b_1"),
        "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Dos platos", "body", "Pide antes de las 11:30"),
            "instagram-lab/b_1/p_1-1.jpg", false)),
        "Hoy toca lentejas",
        List.of("#benicassim"),
        "empujando el postre nuevo",
        NOW);
  }

  @Test
  void draft_starts_in_draft_status() {
    assertThat(draft().status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(draft().scheduledAt()).isEmpty();
  }

  @Test
  void scheduling_moves_to_scheduled_and_keeps_the_owners_zone() {
    InstagramPost post = draft();
    Instant at = NOW.plus(Duration.ofHours(2));

    post.schedule(at, "Europe/Madrid", NOW);

    assertThat(post.status()).isEqualTo(InstagramPostStatus.SCHEDULED);
    assertThat(post.scheduledAt()).contains(at);
    assertThat(post.scheduledTimezone()).contains("Europe/Madrid");
  }

  @Test
  void scheduling_in_the_past_is_rejected() {
    InstagramPost post = draft();

    assertThatThrownBy(() -> post.schedule(NOW.minusSeconds(1), "Europe/Madrid", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("past");
  }

  @Test
  void scheduling_beyond_the_horizon_is_rejected() {
    InstagramPost post = draft();
    Instant tooFar = NOW.plus(Duration.ofDays(InstagramPost.MAX_SCHEDULE_HORIZON_DAYS + 1));

    assertThatThrownBy(() -> post.schedule(tooFar, "Europe/Madrid", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("60");
  }

  @Test
  void cancelling_a_schedule_returns_it_to_draft_and_clears_the_time() {
    InstagramPost post = draft();
    post.schedule(NOW.plus(Duration.ofHours(2)), "Europe/Madrid", NOW);

    post.cancelSchedule();

    assertThat(post.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(post.scheduledAt()).isEmpty();
  }

  @Test
  void cancelling_a_failed_post_clears_the_failure_reason() {
    InstagramPost post = draft();
    post.markFailed("token expired");

    post.cancelSchedule();

    assertThat(post.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(post.failureReason()).isEmpty();
  }

  @Test
  void publishing_records_the_media_id_and_clears_any_earlier_failure() {
    InstagramPost post = draft();
    post.markFailed("token expired");
    post.markPublishing();

    post.markPublished("media_9", NOW);

    assertThat(post.status()).isEqualTo(InstagramPostStatus.PUBLISHED);
    assertThat(post.igMediaId()).contains("media_9");
    assertThat(post.publishedAt()).contains(NOW);
    assertThat(post.failureReason()).isEmpty();
  }

  @Test
  void a_published_post_can_no_longer_be_edited_or_scheduled() {
    InstagramPost post = draft();
    post.markPublishing();
    post.markPublished("media_9", NOW);

    assertThatThrownBy(() -> post.replaceCaption("altra cosa", List.of()))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> post.schedule(NOW.plusSeconds(60), "Europe/Madrid", NOW))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void isEditable_reflects_the_draft_scheduled_failed_published_and_publishing_states() {
    InstagramPost draft = draft();
    assertThat(draft.isEditable()).isTrue();

    InstagramPost scheduled = draft();
    scheduled.schedule(NOW.plus(Duration.ofHours(2)), "Europe/Madrid", NOW);
    assertThat(scheduled.isEditable()).isTrue();

    InstagramPost failed = draft();
    failed.markFailed("token expired");
    assertThat(failed.isEditable()).isTrue();

    InstagramPost publishing = draft();
    publishing.markPublishing();
    assertThat(publishing.isEditable()).isFalse();

    InstagramPost published = draft();
    published.markPublishing();
    published.markPublished("media_9", NOW);
    assertThat(published.isEditable()).isFalse();
  }

  @Test
  void replacing_the_creative_swaps_the_image_key() {
    InstagramPost post = draft();

    post.replaceSlides("zinc-dark", List.of(new InstagramPost.Slide("quote-card",
        Map.of("headline", "Nuevo"), "instagram-lab/b_1/p_1-2.jpg", false)));

    assertThat(post.slides().get(0).templateKey()).isEqualTo("quote-card");
    assertThat(post.slides().get(0).imageKey()).isEqualTo("instagram-lab/b_1/p_1-2.jpg");
  }

  @Test
  void a_new_draft_carries_no_custom_image() {
    assertThat(draft().slides().get(0).customImage()).isFalse();
  }

  @Test
  void replacing_the_image_swaps_the_key_and_marks_it_custom() {
    InstagramPost post = draft();

    post.replaceImage(0, "instagram-lab/b_1/p_1-2.jpg");

    assertThat(post.slides().get(0).imageKey()).isEqualTo("instagram-lab/b_1/p_1-2.jpg");
    assertThat(post.slides().get(0).customImage()).isTrue();
  }

  @Test
  void replacing_the_image_on_a_published_post_is_rejected() {
    InstagramPost post = draft();
    post.markPublished("media_1", Instant.parse("2026-08-25T09:00:00Z"));

    assertThatThrownBy(() -> post.replaceImage(0, "instagram-lab/b_1/p_1-2.jpg"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void re_rendering_the_creative_clears_the_custom_image_mark() {
    InstagramPost post = draft();
    post.replaceImage(0, "instagram-lab/b_1/p_1-2.jpg");

    post.replaceSlides("zinc-dark", List.of(new InstagramPost.Slide("quote-card",
        Map.of("headline", "Nuevo"), "instagram-lab/b_1/p_1-3.jpg", false)));

    assertThat(post.slides().get(0).customImage()).isFalse();
  }

  private static InstagramPost.Slide slide(String key, String imageKey) {
    return new InstagramPost.Slide(key, Map.of("headline", "h"), imageKey, false);
  }

  @Test
  void draftWithSlidesHoldsThemInOrder() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        List.of(slide("carousel-cover", "k1"), slide("carousel-item", "k2")),
        "caption", List.of("#a"), null, Instant.EPOCH);
    assertEquals(2, post.slides().size());
    assertEquals("carousel-cover", post.slides().get(0).templateKey());
    assertEquals("k2", post.slides().get(1).imageKey());
  }

  @Test
  void draftRefusesZeroAndElevenSlides() {
    assertThrows(IllegalArgumentException.class, () -> InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        List.of(), "c", List.of(), null, Instant.EPOCH));
    List<InstagramPost.Slide> eleven = java.util.stream.IntStream.rangeClosed(1, 11)
        .mapToObj(i -> slide("carousel-item", "k" + i)).toList();
    assertThrows(IllegalArgumentException.class, () -> InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        eleven, "c", List.of(), null, Instant.EPOCH));
  }

  @Test
  void replaceSlidesSwapsTheListAndKeepsLifecycleGuards() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        List.of(slide("offer-card", "k1")), "c", List.of(), null, Instant.EPOCH);
    post.replaceSlides("cream", List.of(slide("carousel-cover", "k2"), slide("carousel-item", "k3")));
    assertEquals("cream", post.palette());
    assertEquals(2, post.slides().size());
    post.markPublishing();
    assertThrows(IllegalStateException.class,
        () -> post.replaceSlides("cream", List.of(slide("offer-card", "k4"))));
  }

  @Test
  void replaceImageTargetsOneSlideAndMarksItCustom() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        List.of(slide("carousel-cover", "k1"), slide("carousel-item", "k2")),
        "c", List.of(), null, Instant.EPOCH);
    post.replaceImage(1, "k2b");
    assertFalse(post.slides().get(0).customImage());
    assertTrue(post.slides().get(1).customImage());
    assertEquals("k2b", post.slides().get(1).imageKey());
    assertThrows(IllegalArgumentException.class, () -> post.replaceImage(2, "k9"));
  }

  @Test
  void generatingRowStartsEmptyAndIsNotEditable() {
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), "nota", true, DesignMode.TEMPLATE,
        Instant.EPOCH);
    assertEquals(InstagramPostStatus.GENERATING, post.status());
    assertTrue(post.slides().isEmpty());
    assertTrue(post.carouselRequested());
    assertFalse(post.isEditable());
    assertThrows(IllegalStateException.class,
        () -> post.replaceSlides("cream", List.of(slide("offer-card", "k1"))));
  }

  @Test
  void generatingCarriesTheDesignMode() {
    InstagramPost ai = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), "nota", true, DesignMode.AI, Instant.EPOCH);
    assertEquals(DesignMode.AI, ai.designMode());
    InstagramPost template = InstagramPost.generating(
        InstagramPostId.of("p2"), BotId.of("b1"), null, false, DesignMode.TEMPLATE, Instant.EPOCH);
    assertEquals(DesignMode.TEMPLATE, template.designMode());
  }

  @Test
  void completeGenerationFlipsToDraftWithValidatedSlides() {
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), null, false, DesignMode.TEMPLATE, Instant.EPOCH);
    post.completeGeneration("zinc-dark", List.of(slide("photo-card", "k1")), "caption", List.of("#a"));
    assertEquals(InstagramPostStatus.DRAFT, post.status());
    assertEquals("zinc-dark", post.palette());
    assertEquals(1, post.slides().size());
    assertTrue(post.isEditable());
    assertThrows(IllegalStateException.class,
        () -> post.completeGeneration("cream", List.of(slide("photo-card", "k2")), "c", List.of()));
  }

  @Test
  void completeGenerationRefusesAnEmptyDeck() {
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), null, false, DesignMode.TEMPLATE, Instant.EPOCH);
    assertThrows(IllegalArgumentException.class,
        () -> post.completeGeneration("zinc-dark", List.of(), "c", List.of()));
  }

  @Test
  void generationFailureAndRetryRoundTrip() {
    Instant createdAt = Instant.EPOCH;
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), null, true, DesignMode.TEMPLATE, createdAt);
    assertEquals(createdAt, post.generationStartedAt().orElseThrow());
    post.markGenerationFailed("gemini timed out");
    assertEquals(InstagramPostStatus.FAILED, post.status());
    assertFalse(post.isEditable()); // failed with zero slides: nothing to edit

    Instant retriedAt = createdAt.plus(Duration.ofMinutes(30));
    post.markRetrying(retriedAt);
    assertEquals(InstagramPostStatus.GENERATING, post.status());
    assertTrue(post.failureReason().isEmpty());
    // The sweeper's clock refreshes on retry — it must not still read the original createdAt,
    // which is exactly what let a freshly retried row race the sweeper on the very next tick.
    assertEquals(retriedAt, post.generationStartedAt().orElseThrow());
    assertThrows(IllegalStateException.class, () -> post.markRetrying(retriedAt)); // only FAILED
  }

  @Test
  void refreshingTheGenerationStartRestartsTheSweepersClockOnlyWhileGenerating() {
    Instant createdAt = Instant.EPOCH;
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p1"), BotId.of("b1"), null, false, DesignMode.TEMPLATE, createdAt);

    // The row is stamped when it is created, which is also when it is queued. The worker restamps
    // when it actually starts, so the sweep measures work rather than time spent in the queue.
    Instant pickedUp = createdAt.plus(Duration.ofMinutes(4));
    post.refreshGenerationStart(pickedUp);
    assertEquals(pickedUp, post.generationStartedAt().orElseThrow());

    post.markGenerationFailed("gemini timed out");
    assertThrows(IllegalStateException.class, () -> post.refreshGenerationStart(pickedUp));
  }

  @Test
  void aFailedPublishWithSlidesStaysEditable() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p1"), BotId.of("b1"), "zinc-dark",
        List.of(slide("offer-card", "k1")), "c", List.of(), null, Instant.EPOCH);
    post.markFailed("meta rejected it");
    assertTrue(post.isEditable());
  }

  @Test
  void slidePhotoKeyRoundTrips() {
    InstagramPost.Slide bare = new InstagramPost.Slide("photo-card", Map.of("headline", "h"), "k1", false);
    assertNull(bare.photoKey());
    InstagramPost.Slide withPhoto = bare.withPhoto("instagram-lab/b/p-p1-1.png");
    assertEquals("instagram-lab/b/p-p1-1.png", withPhoto.photoKey());
    // a retouch keeps the photo source; a re-render built from withImage keeps it too
    assertEquals("instagram-lab/b/p-p1-1.png", withPhoto.withImage("k2", true).photoKey());
  }

}
