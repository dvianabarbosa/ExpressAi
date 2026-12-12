package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ScheduleInstagramPostUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ScheduleInstagramPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private ScheduleInstagramPostService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    Clock clock = () -> NOW;
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    service = new ScheduleInstagramPostService(bots, posts, clock);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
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

  @Test
  void a_local_time_plus_zone_is_stored_as_the_matching_instant() {
    // 2026-08-26T09:00 in Europe/Madrid (CEST, UTC+2) -> 2026-08-26T07:00:00Z
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));

    InstagramPost post = service.schedule(new Command(
        OWNER, BOT_ID, POST_ID, LocalDateTime.parse("2026-08-26T09:00"), "Europe/Madrid"));

    assertThat(post.scheduledAt()).contains(Instant.parse("2026-08-26T07:00:00Z"));
    assertThat(post.scheduledTimezone()).contains("Europe/Madrid");
    assertThat(post.status()).isEqualTo(InstagramPostStatus.SCHEDULED);
    verify(posts).save(post);
  }

  @Test
  void an_unknown_timezone_is_rejected() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));

    assertThatThrownBy(() -> service.schedule(new Command(
            OWNER, BOT_ID, POST_ID, LocalDateTime.parse("2026-08-26T09:00"), "Mars/Olympus")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Mars/Olympus");

    // Rejected here, at schedule time, rather than resurfacing at fire time when nobody is
    // watching — so nothing should have been persisted.
    verify(posts, never()).save(any());
  }

  @Test
  void scheduling_in_the_past_is_rejected() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));

    assertThatThrownBy(() -> service.schedule(new Command(
            OWNER, BOT_ID, POST_ID, LocalDateTime.parse("2020-01-01T09:00"), "Europe/Madrid")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("past");

    verify(posts, never()).save(any());
  }

  @Test
  void cancelling_returns_the_post_to_draft() {
    InstagramPost scheduled = draftPost();
    scheduled.schedule(NOW.plusSeconds(3600), "Europe/Madrid", NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(scheduled));

    InstagramPost cancelled = service.cancel(OWNER, BOT_ID, POST_ID);

    assertThat(cancelled.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(cancelled.scheduledAt()).isEmpty();
    assertThat(cancelled.scheduledTimezone()).isEmpty();
    verify(posts).save(cancelled);
  }


  @Test
  void aPostThatNeverFinishedGeneratingCannotBeScheduled() {
    InstagramPost failed =
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    failed.markGenerationFailed("gemini died");
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failed));

    assertThatThrownBy(() -> service.schedule(new Command(
            OWNER, BOT_ID, POST_ID, LocalDateTime.parse("2026-08-26T09:00"), "Europe/Madrid")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("has not finished generating");

    verify(posts, never()).save(any());
  }

  @Test
  void aStillGeneratingPostCannotBeScheduled() {
    when(posts.findById(POST_ID)).thenReturn(
        Optional.of(InstagramPost.generating(
            POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() -> service.schedule(new Command(
            OWNER, BOT_ID, POST_ID, LocalDateTime.parse("2026-08-26T09:00"), "Europe/Madrid")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("has not finished generating");

    verify(posts, never()).save(any());
  }
}
