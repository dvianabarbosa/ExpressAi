package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ReplaceSlidePhotoUseCase.Command;
import com.expressai.application.port.out.BotRepository;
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
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/** The owner-upload half of a slide's photo — as opposed to {@link
 *  ReplaceInstagramPostImageServiceTest}, which swaps the whole rendered composite. */
class ReplaceSlidePhotoServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-27T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  /** The row carries the adapter's configured prefix; the next-key computation must not feed it
   *  back as a suffix — see {@code EditInstagramPostServiceTest#STORED_KEY}. */
  private static final String KEY_0 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String KEY_1 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";
  private static final String PHOTO_KEY_1 = "dailymenu/instagram-lab/b_1/p_1-p2-1.png";
  private static final String KEY_2 = "dailymenu/instagram-lab/b_1/p_1-s3-1.jpg";

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramCreativeRenderer renderer;
  private ObjectStorageGateway storage;
  private ReplaceSlidePhotoService service;
  private InstagramPost post;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    renderer = mock(InstagramCreativeRenderer.class);
    storage = mock(ObjectStorageGateway.class);
    post = existingPost();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(post));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(renderer.renderJpeg(any())).thenReturn(new byte[] {9, 9, 9});
    when(storage.upload(any())).thenAnswer(i -> {
      StoredObjectRequest req = i.getArgument(0);
      return new StoredObject("dailymenu/" + req.keySuffix(), "https://bucket/" + req.keySuffix());
    });
    service = new ReplaceSlidePhotoService(bots, posts, renderer, storage);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  /** Slide 0 has no photo slot; slide 1 is a photo-menu with a prior photo; slide 2 is an
   *  untouched neighbour. */
  private InstagramPost existingPost() {
    return InstagramPost.draft(POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "body", "Con alioli", "price", "5€",
                    "image_brief", "smoky red texture"),
                KEY_1, false, PHOTO_KEY_1),
            new InstagramPost.Slide("carousel-cta", Map.of("headline", "Pide ya"), KEY_2, false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  private static byte[] pngOf(int width, int height) {
    try {
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  private static byte[] jpegOf(int width, int height) {
    try {
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "jpg", out);
      return out.toByteArray();
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  private InstagramPost savedPost() {
    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(saved.capture());
    return saved.getValue();
  }

  private List<RenderRequest> renderRequests() {
    ArgumentCaptor<RenderRequest> requests = ArgumentCaptor.forClass(RenderRequest.class);
    verify(renderer).renderJpeg(requests.capture());
    return List.of(requests.getValue());
  }

  @Test
  void ownerPhotoLandsOnTheSlideAndRerendersIt() {
    byte[] png = pngOf(1200, 1600);

    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, png, "image/png"));

    InstagramPost saved = savedPost();
    assertThat(saved.slides().get(1).photoKey()).contains("-p2-");
    assertThat(saved.slides().get(1).imageKey()).isNotEqualTo(KEY_1);
    assertThat(saved.slides().get(1).customImage()).isFalse();
    // Neighbours untouched.
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(KEY_0);
    assertThat(saved.slides().get(2).imageKey()).isEqualTo(KEY_2);

    assertThat(renderRequests().get(0).photoDataUrl()).startsWith("data:image/png");
    assertThat(renderRequests().get(0).templateKey()).isEqualTo("photo-menu");
    assertThat(renderRequests().get(0).palette()).isEqualTo("signal-green");
    assertThat(renderRequests().get(0).pageNumber()).isNull();
  }

  @Test
  void aJpegPhotoIsAlsoAccepted() {
    byte[] jpeg = jpegOf(1200, 1600);

    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, jpeg, "image/jpeg"));

    assertThat(savedPost().slides().get(1).photoKey()).endsWith(".jpg");
    assertThat(renderRequests().get(0).photoDataUrl()).startsWith("data:image/jpeg");
  }

  @Test
  void aCarouselPhotoItemSlideCarriesItsPageNumberOnRerender() {
    InstagramPost deck = InstagramPost.draft(POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("carousel-photo-item",
                Map.of("headline", "Bravas", "body", "Con alioli", "image_brief", "smoky"),
                KEY_1, false, PHOTO_KEY_1),
            new InstagramPost.Slide("carousel-cta", Map.of("headline", "Pide ya"), KEY_2, false)),
        "cap", List.of(), null, NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(deck));

    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png"));

    assertThat(renderRequests().get(0).pageNumber())
        .isEqualTo(new RenderRequest.PageNumber(2, 3));
  }

  @Test
  void aNonPhotoTemplateSlideIsRefused() {
    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 0, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void tooSmallAPhotoIsRefused() {
    byte[] tooSmall = pngOf(800, 900);

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, tooSmall, "image/png")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("1080");
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void bytesWithoutAKnownImageSignatureAreRejected() {
    byte[] garbage = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, garbage, "image/png")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void aPhotoOverTheSizeCapIsRejected() {
    byte[] oversized = new byte[8 * 1024 * 1024 + 1];
    byte[] magic = {(byte) 0x89, 'P', 'N', 'G'};
    System.arraycopy(magic, 0, oversized, 0, magic.length);

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, oversized, "image/png")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void theGenerationIsSharedAcrossThePhotoAndTheRender() {
    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png"));

    ArgumentCaptor<StoredObjectRequest> uploads = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage, org.mockito.Mockito.times(2)).upload(uploads.capture());
    List<StoredObjectRequest> requests = uploads.getAllValues();
    assertThat(requests.get(0).keySuffix()).isEqualTo("instagram-lab/b_1/p_1-p2-2.png");
    assertThat(requests.get(1).keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s2-2.jpg");
  }

  @Test
  void oldPhotoAndOldImageAreDeletedOnlyAfterSave() {
    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png"));

    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(PHOTO_KEY_1);
    order.verify(storage).delete(KEY_1);
  }

  @Test
  void aSlideWithNoPriorPhotoDeletesOnlyTheOldImageKey() {
    InstagramPost freshPhoto = InstagramPost.draft(POST_ID, BOT_ID, "signal-green",
        List.of(
            new InstagramPost.Slide("carousel-cover", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("photo-menu",
                Map.of("headline", "Bravas", "body", "Con alioli", "image_brief", "smoky"),
                KEY_1, false)),
        "cap", List.of(), null, NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(freshPhoto));

    service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png"));

    verify(storage).delete(KEY_1);
    verify(storage, org.mockito.Mockito.times(1)).delete(any());
  }

  @Test
  void anOutOfRangeSlideIndexIsRefusedBeforeValidatingThePhoto() {
    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 5, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void aPostNoLongerEditableIsRefused() {
    post.markPublishing();

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(IllegalStateException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void aRequesterWhoDoesNotOwnTheBotIsRefused() {
    assertThatThrownBy(() -> service.replace(
            new Command(UserId.of("u_intruder"), BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(BotOwnershipException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void aBotWithoutTheLabCapabilityIsRefused() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));

    assertThatThrownBy(() ->
            service.replace(new Command(OWNER, BOT_ID, POST_ID, 1, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(CapabilityNotProvisionedException.class);
    verify(storage, never()).upload(any());
  }

  @Test
  void aPostBelongingToAnotherBotIsRejected() {
    Bot otherBot = Bot.create(BotId.of("b_2"), OWNER, "Other", "sharp", NOW);
    otherBot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    when(bots.findById(BotId.of("b_2"))).thenReturn(Optional.of(otherBot));

    assertThatThrownBy(() -> service.replace(
            new Command(OWNER, BotId.of("b_2"), POST_ID, 1, pngOf(1200, 1600), "image/png")))
        .isInstanceOf(IllegalArgumentException.class);
    verify(storage, never()).upload(any());
  }
}
