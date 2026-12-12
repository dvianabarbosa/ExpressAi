package com.expressai.persistence.instagrampost;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotRepositoryAdapter.class, UserRepositoryAdapter.class, InstagramPostRepositoryAdapter.class})
class InstagramPostRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant NOW =
      Instant.parse("2026-08-25T09:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired InstagramPostRepository posts;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  @BeforeEach
  void seedOwnerAndBots() {
    UserId ownerId = UserId.of("u_owner_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), NOW));
    bots.save(Bot.create(BotId.of("b_1"), ownerId, "Ana", "Friendly host", NOW));
    bots.save(Bot.create(BotId.of("b_2"), ownerId, "Other", "Friendly host", NOW));
  }

  private InstagramPost draft(String id, String botId) {
    return draft(id, botId, NOW);
  }

  private InstagramPost draft(String id, String botId, Instant createdAt) {
    return InstagramPost.draft(
        InstagramPostId.of(id), BotId.of(botId), "signal-green",
        List.of(new InstagramPost.Slide(
            "offer-card",
            Map.of("headline", "Dos platos", "body", "Pide antes de las 11:30"),
            "instagram-lab/" + botId + "/" + id + "-1.jpg", false)),
        "Hoy toca lentejas", List.of("#benicassim"), "empuja el postre", createdAt);
  }

  @Test
  void a_saved_post_round_trips_with_its_fields_and_hashtags() {
    InstagramPost post = draft("p_1", "b_1");

    posts.save(post);
    InstagramPost reloaded = posts.findById(InstagramPostId.of("p_1")).orElseThrow();

    assertThat(reloaded.slides().get(0).templateKey()).isEqualTo("offer-card");
    assertThat(reloaded.palette()).isEqualTo("signal-green");
    assertThat(reloaded.slides().get(0).fields())
        .containsExactlyInAnyOrderEntriesOf(
            Map.of("headline", "Dos platos", "body", "Pide antes de las 11:30"));
    assertThat(reloaded.caption()).isEqualTo("Hoy toca lentejas");
    assertThat(reloaded.hashtags()).containsExactly("#benicassim");
    assertThat(reloaded.slides().get(0).imageKey()).isEqualTo("instagram-lab/b_1/p_1-1.jpg");
    assertThat(reloaded.ownerNote()).hasValue("empuja el postre");
    assertThat(reloaded.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(reloaded.botId()).isEqualTo(BotId.of("b_1"));
    assertThat(reloaded.createdAt()).isEqualTo(NOW);
  }

  @Test
  void the_design_note_round_trips() {
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p_note"), BotId.of("b_1"), "empuja el postre",
        "minimalista, fondo negro", false,
        com.expressai.domain.enums.DesignMode.AI, NOW);

    posts.save(post);
    InstagramPost reloaded = posts.findById(InstagramPostId.of("p_note")).orElseThrow();

    assertThat(reloaded.designNote()).hasValue("minimalista, fondo negro");
  }

  @Test
  void the_custom_image_mark_round_trips() {
    InstagramPost post = draft("p_custom", "b_1");
    post.replaceImage(0, "instagram-lab/b_1/p_custom-2.jpg");

    posts.save(post);
    InstagramPost reloaded = posts.findById(InstagramPostId.of("p_custom")).orElseThrow();

    assertThat(reloaded.slides().get(0).customImage()).isTrue();
    assertThat(reloaded.slides().get(0).imageKey()).isEqualTo("instagram-lab/b_1/p_custom-2.jpg");
  }

  @Test
  void findDueScheduled_returns_only_scheduled_posts_whose_time_has_passed() {
    InstagramPost due = draft("p_due", "b_1");
    due.schedule(NOW.minus(Duration.ofHours(1)), "Europe/Madrid", NOW.minus(Duration.ofHours(2)));
    posts.save(due);

    InstagramPost future = draft("p_future", "b_1");
    future.schedule(NOW.plus(Duration.ofHours(1)), "Europe/Madrid", NOW);
    posts.save(future);

    InstagramPost stillDraft = draft("p_draft", "b_1");
    posts.save(stillDraft);

    InstagramPost published = draft("p_published", "b_1");
    published.markPublished("ig_media_1", NOW);
    posts.save(published);

    List<InstagramPost> result = posts.findDueScheduled(NOW, 10);

    assertThat(result).extracting(InstagramPost::id).containsExactly(InstagramPostId.of("p_due"));
  }

  @Test
  void claimForPublishing_succeeds_once_and_then_fails() {
    InstagramPost post = draft("p_claim", "b_1");
    post.schedule(NOW.plus(Duration.ofHours(1)), "Europe/Madrid", NOW);
    posts.save(post);

    assertThat(posts.claimForPublishing(post.id())).isTrue();
    assertThat(posts.claimForPublishing(post.id())).isFalse();
    assertThat(posts.findById(post.id()).orElseThrow().status())
        .isEqualTo(InstagramPostStatus.PUBLISHING);
  }

  @Test
  void claimForPublishing_claims_a_DRAFT_so_two_publish_clicks_cannot_both_win() {
    // The common case by far: the owner generates a post and presses Publish. Nothing is written
    // to the row until the whole publish completes — tens of seconds, because the Graph call
    // polls the media container — so without the claim a reload or a second tab would put a
    // second real post on a live public feed.
    InstagramPost post = draft("p_claim_draft", "b_1");
    posts.save(post);
    assertThat(posts.findById(post.id()).orElseThrow().status())
        .isEqualTo(InstagramPostStatus.DRAFT);

    assertThat(posts.claimForPublishing(post.id())).isTrue();
    assertThat(posts.claimForPublishing(post.id())).isFalse();
    assertThat(posts.findById(post.id()).orElseThrow().status())
        .isEqualTo(InstagramPostStatus.PUBLISHING);
  }

  @Test
  void claimForPublishing_claims_a_FAILED_post_so_a_retry_is_guarded_too() {
    InstagramPost post = draft("p_claim_failed", "b_1");
    post.markFailed("(#9007) Media ID is not available");
    posts.save(post);

    assertThat(posts.claimForPublishing(post.id())).isTrue();
    assertThat(posts.claimForPublishing(post.id())).isFalse();
  }

  @Test
  void claimForPublishing_refuses_a_post_that_is_already_PUBLISHED() {
    InstagramPost post = draft("p_claim_published", "b_1");
    post.markPublished("ig_media_1", NOW);
    posts.save(post);

    assertThat(posts.claimForPublishing(post.id())).isFalse();
    assertThat(posts.findById(post.id()).orElseThrow().status())
        .isEqualTo(InstagramPostStatus.PUBLISHED);
  }

  @Test
  void slidesRoundTripInOrder() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p_slides"), BotId.of("b_1"), "zinc-dark",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), "instagram-lab/b_1/p_slides-s1-1.jpg", false),
            new InstagramPost.Slide("carousel-item", Map.of("headline", "Bravas", "body", "Con alioli"), "instagram-lab/b_1/p_slides-s2-1.jpg", true)),
        "caption", List.of("#a", "#b"), "note", NOW);
    posts.save(post);

    InstagramPost loaded = posts.findById(post.id()).orElseThrow();
    assertThat(loaded.slides()).hasSize(2);
    assertThat(loaded.slides().get(0).templateKey()).isEqualTo("carousel-cover");
    assertThat(loaded.slides().get(1).imageKey()).isEqualTo("instagram-lab/b_1/p_slides-s2-1.jpg");
    assertThat(loaded.slides().get(1).customImage()).isTrue();
    assertThat(loaded.slides().get(1).fields())
        .containsExactlyInAnyOrderEntriesOf(Map.of("headline", "Bravas", "body", "Con alioli"));
  }

  @Test
  void countCreatedSince_counts_only_this_bots_posts_inside_the_window() {
    Instant since = NOW.minus(Duration.ofDays(1));
    posts.save(draft("p_c1", "b_1", NOW.minus(Duration.ofHours(2))));
    posts.save(draft("p_c2", "b_1", NOW.minus(Duration.ofHours(1))));
    posts.save(draft("p_c3", "b_1", NOW.minus(Duration.ofDays(2))));
    posts.save(draft("p_c4", "b_2", NOW.minus(Duration.ofHours(1))));

    assertThat(posts.countCreatedSince(BotId.of("b_1"), since)).isEqualTo(2);
  }

  @Test
  void generatingRowRoundTripsWithEmptySlidesAndCarouselFlag() {
    Instant createdAt = Instant.parse("2026-08-27T10:00:00Z");
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p_gen"), BotId.of("b_1"), "nota", true, DesignMode.TEMPLATE,
        createdAt);
    posts.save(post);
    InstagramPost loaded = posts.findById(post.id()).orElseThrow();
    assertThat(loaded.status()).isEqualTo(InstagramPostStatus.GENERATING);
    assertThat(loaded.slides()).isEmpty();
    assertThat(loaded.carouselRequested()).isTrue();
    // A fresh generation starts with generationStartedAt == createdAt.
    assertThat(loaded.generationStartedAt()).contains(createdAt);
  }

  @Test
  void aRetriedRowsGenerationStartedAtRoundTripsSeparatelyFromCreatedAt() {
    Instant createdAt = Instant.parse("2026-08-27T09:00:00Z");
    Instant retriedAt = createdAt.plus(Duration.ofHours(2));
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p_retry"), BotId.of("b_1"), "nota", false, DesignMode.TEMPLATE,
        createdAt);
    post.markGenerationFailed("gemini died");
    post.markRetrying(retriedAt);

    posts.save(post);
    InstagramPost loaded = posts.findById(post.id()).orElseThrow();

    assertThat(loaded.status()).isEqualTo(InstagramPostStatus.GENERATING);
    assertThat(loaded.createdAt()).isEqualTo(createdAt);
    assertThat(loaded.generationStartedAt()).contains(retriedAt);
  }

  @Test
  void designModeRoundTrips() {
    InstagramPost post = InstagramPost.generating(
        InstagramPostId.of("p_ai"), BotId.of("b_1"), null, false, DesignMode.AI,
        Instant.parse("2026-08-27T10:00:00Z"));
    posts.save(post);
    assertThat(posts.findById(post.id()).orElseThrow().designMode()).isEqualTo(DesignMode.AI);
  }

  @Test
  void photoKeyRoundTrips() {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of("p_photo"), BotId.of("b_1"), "zinc-dark",
        List.of(new InstagramPost.Slide("photo-card", Map.of("headline", "h"),
            "instagram-lab/b_1/p_photo-s1-1.jpg", false, "instagram-lab/b_1/p_photo-p1-1.png")),
        "c", List.of(), null, Instant.parse("2026-08-27T10:00:00Z"));
    posts.save(post);
    assertThat(posts.findById(post.id()).orElseThrow().slides().get(0).photoKey())
        .isEqualTo("instagram-lab/b_1/p_photo-p1-1.png");
  }

  @Test
  void ownerMonthCountSpansAllTheOwnersBots() {
    UserId otherOwnerId = UserId.of("u_other_" + System.nanoTime());
    users.save(User.newSignup(otherOwnerId, Email.of(otherOwnerId.value() + "@example.com"), NOW));
    bots.save(Bot.create(BotId.of("b_other"), otherOwnerId, "Other owner", "Friendly host", NOW));

    Instant since = Instant.parse("2026-08-01T00:00:00Z");
    posts.save(draft("p_om1", "b_1", since.plus(Duration.ofHours(1))));
    posts.save(draft("p_om2", "b_2", since.plus(Duration.ofHours(2))));
    posts.save(draft("p_om_before", "b_1", since.minus(Duration.ofHours(1))));
    posts.save(draft("p_om_other", "b_other", since.plus(Duration.ofHours(1))));

    UserId ownerId = bots.findById(BotId.of("b_1")).orElseThrow().ownerId();
    int count = posts.countCreatedByOwnerSince(ownerId, since);
    assertThat(count).isEqualTo(2);
  }

  @Test
  void findStuckGeneratingReturnsOnlyOldGeneratingRows() {
    Instant now = Instant.parse("2026-08-27T10:00:00Z");
    InstagramPost old = InstagramPost.generating(
        InstagramPostId.of("p_old"), BotId.of("b_1"), null, false, DesignMode.TEMPLATE,
        now.minus(Duration.ofMinutes(20)));
    InstagramPost fresh = InstagramPost.generating(
        InstagramPostId.of("p_fresh"), BotId.of("b_1"), null, false, DesignMode.TEMPLATE, now);
    InstagramPost stillDraft = draft("p_draft2", "b_1", now.minus(Duration.ofMinutes(30)));
    posts.save(old);
    posts.save(fresh);
    posts.save(stillDraft);

    List<InstagramPost> stuck = posts.findStuckGenerating(now.minus(Duration.ofMinutes(10)), 10);

    assertThat(stuck).extracting(p -> p.id().value()).containsExactly("p_old");
  }

  @Test
  void aRetriedRowWithAnOldCreatedAtButAFreshGenerationStartedAtIsNotSwept() {
    // The exact race the sweeper must not lose to: a FAILED row typically sits well past the
    // sweep timeout before the owner notices and retries it, so createdAt alone would make a
    // freshly resubmitted worker look stuck on the very next tick. generation_started_at is what
    // the sweep actually keys on, and it must reflect the retry, not the original creation.
    Instant now = Instant.parse("2026-08-27T10:00:00Z");
    Instant oldCreatedAt = now.minus(Duration.ofDays(2));
    InstagramPost retried = InstagramPost.generating(
        InstagramPostId.of("p_retried"), BotId.of("b_1"), null, false, DesignMode.TEMPLATE,
        oldCreatedAt);
    retried.markGenerationFailed("gemini died");
    retried.markRetrying(now.minus(Duration.ofMinutes(1))); // freshly resubmitted, seconds ago
    posts.save(retried);

    List<InstagramPost> stuck = posts.findStuckGenerating(now.minus(Duration.ofMinutes(10)), 10);

    assertThat(stuck).isEmpty();
  }
}
