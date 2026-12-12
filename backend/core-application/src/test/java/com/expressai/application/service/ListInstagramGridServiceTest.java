package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ListInstagramGridUseCase.Command;
import com.expressai.application.port.in.ListInstagramGridUseCase.GridCell;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramGateway;
import com.expressai.application.port.out.InstagramGateway.RecentMedia;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListInstagramGridServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramGateway instagram;
  private ObjectStorageGateway storage;
  private ListInstagramGridService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    instagram = mock(InstagramGateway.class);
    storage = mock(ObjectStorageGateway.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(connectedBot()));
    service = new ListInstagramGridService(bots, posts, instagram, storage, 15);
  }

  private Bot connectedBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "the-token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private InstagramPost publishedPost(String id, String imageKey, Instant publishedAt) {
    InstagramPost post = InstagramPost.draft(
        InstagramPostId.of(id), BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            imageKey, false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
    post.markPublished("ig_media_" + id, publishedAt);
    return post;
  }

  @Test
  void real_recent_media_is_returned_when_the_gateway_call_succeeds() {
    when(instagram.fetchRecentMedia(eq("the-token"), anyInt())).thenReturn(List.of(
        new RecentMedia("M2", "https://cdn.test/m2.jpg", Instant.parse("2026-08-20T10:00:00Z")),
        new RecentMedia("M1", "https://cdn.test/m1.jpg", Instant.parse("2026-08-19T10:00:00Z"))));

    List<GridCell> cells = service.list(new Command(OWNER, BOT_ID));

    assertThat(cells).containsExactly(
        new GridCell("https://cdn.test/m2.jpg", Instant.parse("2026-08-20T10:00:00Z")),
        new GridCell("https://cdn.test/m1.jpg", Instant.parse("2026-08-19T10:00:00Z")));
    // The fallback must not have been touched when the real feed already answered.
    org.mockito.Mockito.verifyNoInteractions(posts, storage);
  }

  @Test
  void the_fallback_fires_when_the_gateway_call_fails() {
    when(instagram.fetchRecentMedia(eq("the-token"), anyInt()))
        .thenThrow(new RuntimeException("Instagram is down"));
    Instant publishedAt = Instant.parse("2026-08-18T10:00:00Z");
    when(posts.findRecentPublished(eq(BOT_ID), anyInt()))
        .thenReturn(List.of(publishedPost("p_1", "instagram-lab/b_1/p_1-1.jpg", publishedAt)));
    when(storage.presignGet(eq("instagram-lab/b_1/p_1-1.jpg"), any()))
        .thenReturn("https://signed.example/p_1-1.jpg");

    List<GridCell> cells = service.list(new Command(OWNER, BOT_ID));

    assertThat(cells).containsExactly(new GridCell("https://signed.example/p_1-1.jpg", publishedAt));
  }
}
