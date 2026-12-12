package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.DeleteInstagramPostUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DeleteInstagramPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final BotId OTHER_BOT_ID = BotId.of("b_2");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private DeleteInstagramPostService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    service = new DeleteInstagramPostService(bots, posts);
  }

  private Bot ownedBot(BotId botId) {
    Bot bot = Bot.create(botId, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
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
  void deleting_a_post_removes_it() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));

    service.delete(new Command(OWNER, BOT_ID, POST_ID));

    verify(posts).delete(POST_ID);
  }

  @Test
  void a_post_belonging_to_another_bot_is_refused_without_deleting() {
    // The post is really BOT_ID's, but the command claims OTHER_BOT_ID — both bots exist, are
    // owned by the same user and hold the capability, so only the pair check can catch this.
    when(bots.findById(OTHER_BOT_ID)).thenReturn(Optional.of(ownedBot(OTHER_BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(draftPost()));

    assertThatThrownBy(() -> service.delete(new Command(OWNER, OTHER_BOT_ID, POST_ID)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not belong to bot");

    verify(posts, never()).delete(any());
  }

  @Test
  void deleting_from_a_bot_the_requester_does_not_own_is_refused_without_deleting() {
    Bot bot = Bot.create(BOT_ID, UserId.of("u_someone_else"), "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.delete(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(BotOwnershipException.class);

    verify(posts, never()).delete(any());
  }

  @Test
  void deleting_on_a_bot_without_the_capability_is_refused_without_deleting() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.delete(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(CapabilityNotProvisionedException.class);

    verify(posts, never()).delete(any());
  }


  @Test
  void aStillGeneratingPostCannotBeDeleted() {
    // The worker is still holding this id: deleting the row now would leave a generation that
    // completes into nothing (and its uploaded objects orphaned).
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(
        Optional.of(InstagramPost.generating(
            POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW)));

    assertThatThrownBy(() -> service.delete(new Command(OWNER, BOT_ID, POST_ID)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("still generating");

    verify(posts, never()).delete(any());
  }

  @Test
  void aFailedGenerationWithNoSlidesCanStillBeDeleted() {
    // The other side of the same coin: once generation has failed, the row is the owner's to
    // clear away even though it never produced a slide.
    InstagramPost failed =
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    failed.markGenerationFailed("gemini died");
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(ownedBot(BOT_ID)));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(failed));

    service.delete(new Command(OWNER, BOT_ID, POST_ID));

    verify(posts).delete(POST_ID);
  }
}
