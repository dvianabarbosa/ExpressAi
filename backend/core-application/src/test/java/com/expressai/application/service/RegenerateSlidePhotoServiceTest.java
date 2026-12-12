package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.RegenerateSlidePhotoUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class RegenerateSlidePhotoServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-27T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private static final String KEY_0 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String KEY_1 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";
  private static final String PHOTO_KEY_1 = "dailymenu/instagram-lab/b_1/p_1-p2-1.png";

  private static final byte[] PNG = new byte[] {(byte) 0x89, 'P', 'N', 'G', 7, 7};

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramCreativeRenderer renderer;
  private ImageGenerationGateway images;
  private ObjectStorageGateway storage;
  private RegenerateSlidePhotoService service;
  private InstagramPost post;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    renderer = mock(InstagramCreativeRenderer.class);
    images = mock(ImageGenerationGateway.class);
    storage = mock(ObjectStorageGateway.class);
    post = existingPost();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(post));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(renderer.renderJpeg(any())).thenReturn(new byte[] {9, 9, 9});
    when(images.generate(any())).thenReturn(new GeneratedImage(PNG, "image/png"));
    when(storage.upload(any())).thenAnswer(i -> {
      StoredObjectRequest req = i.getArgument(0);
      return new StoredObject("dailymenu/" + req.keySuffix(), "https://bucket/" + req.keySuffix());
    });
    service = new RegenerateSlidePhotoService(bots, posts, renderer, images, storage);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  private InstagramPost existingPost() {
    return InstagramPost.draft(POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "body", "Con alioli", "price", "5€",
                    "image_brief", "cool blue tiles"),
                KEY_1, false, PHOTO_KEY_1)),
        "cap", List.of(), null, NOW);
  }

  private InstagramPost savedPost() {
    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(saved.capture());
    return saved.getValue();
  }

  @Test
  void regenerationFollowsTheEditedImageBrief() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    ArgumentCaptor<ImageRequest> image = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(image.capture());
    assertThat(image.getValue().brief()).isEqualTo("cool blue tiles");
    // The palette's defining hexes steer Gemini, the same way generation does.
    assertThat(image.getValue().paletteColors()).containsExactly("#09090b", "#25D366");

    InstagramPost saved = savedPost();
    assertThat(saved.slides().get(1).photoKey()).isNotEqualTo(PHOTO_KEY_1);
    assertThat(saved.slides().get(1).imageKey()).isNotEqualTo(KEY_1);
    assertThat(saved.slides().get(1).customImage()).isFalse();
    // Untouched neighbour.
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(KEY_0);

    ArgumentCaptor<RenderRequest> render = ArgumentCaptor.forClass(RenderRequest.class);
    verify(renderer).renderJpeg(render.capture());
    assertThat(render.getValue().photoDataUrl())
        .isEqualTo("data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(PNG));
  }

  @Test
  void aSlideWithoutABriefIsRefused() {
    InstagramPost noBrief = InstagramPost.draft(POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "body", "Con alioli"), KEY_1, false)),
        "cap", List.of(), null, NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(noBrief));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("image brief");
    verifyNoInteractions(images);
    verify(posts, never()).save(any());
  }

  @Test
  void aBlankBriefIsAlsoRefused() {
    InstagramPost blankBrief = InstagramPost.draft(POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "image_brief", "   "), KEY_1, false)),
        "cap", List.of(), null, NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(blankBrief));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(images);
  }

  @Test
  void aNonPhotoTemplateSlideIsRefused() {
    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 0)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(images);
    verify(posts, never()).save(any());
  }

  @Test
  void theGenerationIsSharedAcrossThePhotoAndTheRender() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    ArgumentCaptor<StoredObjectRequest> uploads = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage, times(2)).upload(uploads.capture());
    List<StoredObjectRequest> requests = uploads.getAllValues();
    assertThat(requests.get(0).keySuffix()).isEqualTo("instagram-lab/b_1/p_1-p2-2.png");
    assertThat(requests.get(1).keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s2-2.jpg");
  }

  @Test
  void oldPhotoAndOldImageAreDeletedOnlyAfterSave() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(PHOTO_KEY_1);
    order.verify(storage).delete(KEY_1);
  }

  @Test
  void anOutOfRangeSlideIndexIsRefused() {
    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 9)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(images);
  }

  @Test
  void aPostNoLongerEditableIsRefused() {
    post.markPublishing();

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(images);
  }

  @Test
  void aRequesterWhoDoesNotOwnTheBotIsRefused() {
    assertThatThrownBy(() ->
            service.regenerate(new Command(UserId.of("u_intruder"), BOT_ID, POST_ID, 1)))
        .isInstanceOf(BotOwnershipException.class);
    verifyNoInteractions(images);
  }

  @Test
  void aBotWithoutTheLabCapabilityIsRefused() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verifyNoInteractions(images);
  }
}
