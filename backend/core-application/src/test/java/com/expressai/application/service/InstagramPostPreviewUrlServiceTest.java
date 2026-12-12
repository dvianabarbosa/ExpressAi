package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.InstagramPostPreviewUrlUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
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

class InstagramPostPreviewUrlServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private static final String KEY_1 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String KEY_2 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";
  private static final String KEY_3 = "dailymenu/instagram-lab/b_1/p_1-s3-1.jpg";

  private BotRepository bots;
  private InstagramPostRepository posts;
  private ObjectStorageGateway storage;
  private InstagramPostPreviewUrlService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    storage = mock(ObjectStorageGateway.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(existingPost()));
    service = new InstagramPostPreviewUrlService(bots, posts, storage, 15);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  /** Three slides so the per-slide bounds and targeting tests have something to be precise about. */
  private InstagramPost existingPost() {
    return InstagramPost.draft(POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("offer-card", Map.of("headline", "Uno"), KEY_1, false),
            new InstagramPost.Slide("offer-card", Map.of("headline", "Dos"), KEY_2, false),
            new InstagramPost.Slide("offer-card", Map.of("headline", "Tres"), KEY_3, false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  @Test
  void mints_a_presigned_url_for_the_requested_slides_key() {
    when(storage.presignGet(eq(KEY_2), any())).thenReturn("https://bucket/signed-k2");

    String url = service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, 1));

    assertThat(url).isEqualTo("https://bucket/signed-k2");
    verify(storage).presignGet(KEY_2, Duration.ofMinutes(15));
  }

  @Test
  void defaults_to_the_cover_slide_at_index_zero() {
    when(storage.presignGet(eq(KEY_1), any())).thenReturn("https://bucket/signed-k1");

    String url = service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, 0));

    assertThat(url).isEqualTo("https://bucket/signed-k1");
  }

  @Test
  void an_out_of_range_slide_index_is_refused() {
    assertThatThrownBy(() -> service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, 3)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).presignGet(any(), any());
  }

  @Test
  void a_negative_slide_index_is_refused() {
    assertThatThrownBy(() -> service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, -1)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).presignGet(any(), any());
  }

  @Test
  void a_post_belonging_to_another_bot_is_rejected() {
    Bot otherBot = Bot.create(BotId.of("b_2"), OWNER, "Other", "sharp", NOW);
    otherBot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BotId.of("b_2"))).thenReturn(Optional.of(otherBot));

    assertThatThrownBy(
            () -> service.previewUrl(new Command(OWNER, BotId.of("b_2"), POST_ID, 0)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).presignGet(any(), any());
  }

  @Test
  void a_requester_who_does_not_own_the_bot_is_refused() {
    assertThatThrownBy(() ->
            service.previewUrl(new Command(UserId.of("u_intruder"), BOT_ID, POST_ID, 0)))
        .isInstanceOf(BotOwnershipException.class);
    verify(storage, never()).presignGet(any(), any());
  }

  @Test
  void a_bot_without_the_lab_capability_is_refused() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, 0)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(storage, never()).presignGet(any(), any());
  }


  @Test
  void aStillGeneratingPostHasNoSlideToPreview() {
    when(posts.findById(POST_ID)).thenReturn(
        Optional.of(InstagramPost.generating(
            POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() -> service.previewUrl(new Command(OWNER, BOT_ID, POST_ID, 0)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("out of range");

    verify(storage, never()).presignGet(any(), any());
  }
}
