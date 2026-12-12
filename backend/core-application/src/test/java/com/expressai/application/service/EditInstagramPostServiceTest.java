package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.EditInstagramPostUseCase.Command;
import com.expressai.application.port.in.EditInstagramPostUseCase.SlideEdit;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class EditInstagramPostServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-25T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramCreativeRenderer renderer;
  private ImageGenerationGateway images;
  private ObjectStorageGateway storage;
  private EditInstagramPostService service;

  /** The stored slide deck the currently-running test edits against. Set via {@link
   *  #givenStored}; {@link #keep} and {@link #edited} read a slide's template/fields off it so a
   *  test only has to say what changed. */
  private InstagramPost storedPost;

  private final List<RenderRequest> renderedRequests = new ArrayList<>();
  private final List<ImageRequest> imageRequests = new ArrayList<>();
  private final List<String> deletedKeys = new ArrayList<>();

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    renderer = mock(InstagramCreativeRenderer.class);
    images = mock(ImageGenerationGateway.class);
    storage = mock(ObjectStorageGateway.class);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(renderer.renderJpeg(any())).thenAnswer(inv -> {
      renderedRequests.add(inv.getArgument(0));
      return new byte[] {9, 9, 9};
    });
    // Mirrors the real adapter: the key handed back is the requested suffix under the store's
    // configured prefix. Individual tests override this stub when they need to assert on the
    // exact returned key — re-stubbing with when(storage.upload(any())) invokes this answer once
    // more with a null argument to prime the new stub, hence the null guard.
    when(storage.upload(any())).thenAnswer(inv -> {
      StoredObjectRequest request = inv.getArgument(0);
      if (request == null) {
        return null;
      }
      return new StoredObject("dailymenu/" + request.keySuffix(), "https://ignored");
    });
    // A re-render of a photo slide fetches the slide's stored picture back and inlines it.
    when(storage.get(any())).thenReturn(PHOTO_BYTES);
    doAnswer(inv -> {
      deletedKeys.add(inv.getArgument(0));
      return null;
    }).when(storage).delete(any());
    service = new EditInstagramPostService(bots, posts, renderer, images, storage,
        new AiDesignTextRepairService(images));
    givenStored(existingPost());
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private void givenStored(InstagramPost post) {
    storedPost = post;
    when(posts.findById(POST_ID)).thenReturn(Optional.of(post));
  }

  private SlideEdit keep(int sourceIndex) {
    InstagramPost.Slide source = storedPost.slides().get(sourceIndex);
    return new SlideEdit(source.templateKey(), source.fields(), sourceIndex);
  }

  private SlideEdit edited(int sourceIndex, Map<String, String> fields) {
    InstagramPost.Slide source = storedPost.slides().get(sourceIndex);
    return new SlideEdit(source.templateKey(), fields, sourceIndex);
  }

  private Command command(String palette, SlideEdit... slides) {
    return new Command(
        OWNER, BOT_ID, POST_ID, palette, List.of(slides), "Hoy toca bravas.", List.of("#benicassim"));
  }

  private Command singleCommand(Map<String, String> fields, String caption) {
    InstagramPost.Slide source = storedPost.slides().get(0);
    return new Command(
        OWNER, BOT_ID, POST_ID, storedPost.palette(),
        List.of(new SlideEdit(source.templateKey(), fields, 0)), caption, List.of("#benicassim"));
  }

  /** The key as production actually stores it. {@code S3ObjectStorageAdapter} prepends the
   *  configured {@code expressai.s3.key-prefix} (prod: {@code dailymenu/}) to the suffix the
   *  caller asks for and hands the composed key back, so that is what lands in the row. A fixture
   *  with a bare, unprefixed key would let a re-render feed the stored key straight back as a
   *  suffix and never show the prefix compounding — {@code dailymenu/dailymenu/instagram-lab/…}. */
  private static final String STORED_KEY = "dailymenu/instagram-lab/b_1/p_1-1.jpg";

  private InstagramPost existingPost() {
    return InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            STORED_KEY, false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  // Carousel fixture keys. Each carries a real "-{n}" counter suffix (all generation 1) so
  // InstagramImageKeys.nextGeneration can read them the way it reads a production key.
  private static final String K1 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String K2 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";
  private static final String K3 = "dailymenu/instagram-lab/b_1/p_1-s3-1.jpg";
  private static final String K4 = "dailymenu/instagram-lab/b_1/p_1-s4-1.jpg";

  /** cover(K1) + item(K2) + item(K3), palette zinc-dark. {@code thirdSlideCustom} models an
   *  owner retouch on the last slide, so a test can prove it survives edits elsewhere. */
  private InstagramPost carouselPost(boolean thirdSlideCustom) {
    List<InstagramPost.Slide> slides = List.of(
        new InstagramPost.Slide("carousel-cover",
            Map.of("headline", "Bravas de la casa", "body", "Cada viernes"), K1, false),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas clasicas", "body", "Con nuestra salsa secreta"), K2, false),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes"), K3,
            thirdSlideCustom));
    return InstagramPost.draft(
        POST_ID, BOT_ID, "zinc-dark", slides, "Hoy toca bravas.", List.of("#benicassim"), null, NOW);
  }

  // Illustrated-post fixtures: a photo slide carries a second object — the source picture the
  // artboard is drawn around — alongside its rendered composite.
  private static final byte[] PHOTO_BYTES = new byte[] {(byte) 0x89, 'P', 'N', 'G', 7};
  private static final String PHOTO_KEY = "dailymenu/instagram-lab/b_1/p_1-p1-1.png";
  private static final String PHOTO_RENDER_KEY = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String PHOTO_K2 = "dailymenu/instagram-lab/b_1/p_1-p2-1.png";

  private static String expectedPhotoDataUrl() {
    return "data:image/png;base64," + Base64.getEncoder().encodeToString(PHOTO_BYTES);
  }

  /** A single illustrated post: one photo-card whose artboard was rendered around PHOTO_KEY. */
  private InstagramPost photoCardPost() {
    return InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("photo-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30",
                "image_brief", "warm terracotta shapes, soft light"),
            PHOTO_RENDER_KEY, false, PHOTO_KEY)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
  }

  /** cover(K1) + photo-item(K2, drawn around PHOTO_K2) + item(K3), palette zinc-dark. */
  private InstagramPost photoCarouselPost() {
    List<InstagramPost.Slide> slides = List.of(
        new InstagramPost.Slide("carousel-cover",
            Map.of("headline", "Bravas de la casa", "body", "Cada viernes"), K1, false),
        new InstagramPost.Slide("carousel-photo-item",
            Map.of("headline", "Bravas clasicas", "body", "Con nuestra salsa secreta",
                "image_brief", "smoky red texture"), K2, false, PHOTO_K2),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes"), K3, false));
    return InstagramPost.draft(
        POST_ID, BOT_ID, "zinc-dark", slides, "Hoy toca bravas.", List.of("#benicassim"), null, NOW);
  }

  /** cover(K1) + item(K2) + item(K3) + item(K4), palette zinc-dark. */
  private InstagramPost fourSlideCarouselPost() {
    List<InstagramPost.Slide> slides = List.of(
        new InstagramPost.Slide("carousel-cover",
            Map.of("headline", "Bravas de la casa", "body", "Cada viernes"), K1, false),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas clasicas", "body", "Con nuestra salsa secreta"), K2, false),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes"), K3, false),
        new InstagramPost.Slide("carousel-item",
            Map.of("headline", "Bravas veganas", "body", "Sin gluten ni lactosa"), K4, false));
    return InstagramPost.draft(
        POST_ID, BOT_ID, "zinc-dark", slides, "Hoy toca bravas.", List.of("#benicassim"), null, NOW);
  }

  @Test
  void aSingleSlidePostStillEditsThroughTheSamePath() {
    InstagramPost post = service.edit(singleCommand(
        Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
        "Nuevo texto de la publicacion"));

    assertThat(post.caption()).isEqualTo("Nuevo texto de la publicacion");
    assertThat(post.slides().get(0).imageKey()).isEqualTo(STORED_KEY);
    assertThat(renderedRequests).isEmpty();
    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
    verify(storage, never()).delete(any());
  }

  @Test
  void editing_a_field_re_renders_to_a_new_key_and_drops_the_old_object() {
    // The old key must not be overwritten: a presigned URL already handed out would then
    // resolve to bytes the owner never approved.
    when(storage.upload(any()))
        .thenReturn(new StoredObject("dailymenu/instagram-lab/b_1/p_1-2.jpg", "https://ignored"));

    Command commandChangingHeadline = singleCommand(
        Map.of("headline", "Postre nuevo de temporada", "body", "Pide antes de las 11:30"),
        "Hoy toca postre.");

    InstagramPost post = service.edit(commandChangingHeadline);

    assertThat(post.slides().get(0).imageKey()).isEqualTo("dailymenu/instagram-lab/b_1/p_1-2.jpg");
    verify(renderer).renderJpeg(any());

    // The stubbed upload above returns a fixed key regardless of what is asked for, so the
    // real proof that we never overwrite is the *requested* key, not the mocked response.
    // The suffix asked for is the path *under* the store's configured prefix — never the stored
    // key, which already carries it. Handing the stored key back would have the adapter prepend
    // the prefix a second time and walk every re-render one directory deeper, out of the
    // instagram-lab/ namespace lifecycle rules and cost attribution are keyed on.
    ArgumentCaptor<StoredObjectRequest> upload = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(upload.capture());
    assertThat(upload.getValue().keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s1-2.jpg");
    assertThat(upload.getValue().keySuffix()).doesNotContain("dailymenu");

    // The delete, by contrast, takes the full stored key — that is what the object is called.
    verify(storage).delete(STORED_KEY);

    // The delete of the superseded key must only happen once the new state is durable.
    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(STORED_KEY);
  }

  @Test
  void a_second_re_render_stays_inside_the_instagram_lab_namespace() {
    // The compounding bug was self-consistent, so it only showed up as growth: each re-render
    // added another prefix segment. Starting from an already-re-rendered key is what catches it.
    InstagramPost reRendered = InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
            "dailymenu/instagram-lab/b_1/p_1-2.jpg", false)),
        "Hoy toca postre.", List.of("#benicassim"), null, NOW);
    givenStored(reRendered);
    when(storage.upload(any()))
        .thenReturn(new StoredObject("dailymenu/instagram-lab/b_1/p_1-3.jpg", "https://ignored"));

    service.edit(singleCommand(
        Map.of("headline", "Otro postre", "body", "Pide antes de las 11:30"), "Hoy toca postre."));

    ArgumentCaptor<StoredObjectRequest> upload = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(upload.capture());
    assertThat(upload.getValue().keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s1-3.jpg");
  }

  @Test
  void an_edit_that_breaks_the_template_contract_is_refused() {
    String tooLongHeadline = "x".repeat(43); // offer-card's headline maxChars is 42
    Command command = singleCommand(
        Map.of("headline", tooLongHeadline, "body", "Pide antes de las 11:30"), "Hoy toca postre.");

    assertThatThrownBy(() -> service.edit(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("headline");

    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void a_published_post_cannot_be_edited() {
    InstagramPost published = existingPost();
    published.markPublished("ig_media_1", NOW);
    givenStored(published);

    Command command = singleCommand(
        Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"), "Nuevo texto");

    assertThatThrownBy(() -> service.edit(command)).isInstanceOf(IllegalStateException.class);

    verify(posts, never()).save(any());
    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
  }

  @Test
  void an_edit_for_a_post_belonging_to_a_different_bot_is_rejected() {
    // Never trust the {botId, postId} pair handed in from the path: the stored post belongs to
    // BOT_ID, so a command naming a different bot must be refused before any render is spent.
    BotId otherBotId = BotId.of("b_2");
    when(bots.findById(otherBotId)).thenReturn(Optional.of(validBot()));

    Command command = new Command(
        OWNER, otherBotId, POST_ID, "signal-green",
        List.of(new SlideEdit(
            "offer-card", Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"), 0)),
        "Nuevo texto", List.of("#benicassim"));

    assertThatThrownBy(() -> service.edit(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not belong to bot");

    verify(posts, never()).save(any());
    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
  }

  @Test
  void onlyTheChangedSlideRerenders() {
    givenStored(carouselPost(false));

    InstagramPost saved = service.edit(command("zinc-dark",
        keep(0),
        edited(1, Map.of("headline", "Nuevas bravas", "body", "Con receta renovada")),
        keep(2)));

    assertThat(renderedRequests).hasSize(1);
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(K1);
    assertThat(saved.slides().get(1).imageKey()).isNotEqualTo(K2);
    assertThat(saved.slides().get(2).imageKey()).isEqualTo(K3);
    assertThat(deletedKeys).contains(K2);
  }

  @Test
  void reorderRerendersOnlyItemsWhosePageNumberMoved() {
    givenStored(carouselPost(false));

    service.edit(command("zinc-dark", keep(0), keep(2), keep(1)));

    // Both items moved position, so both re-render carrying their new page numbers; the cover,
    // whose position and content are both unchanged, does not.
    assertThat(renderedRequests).hasSize(2);
    assertThat(renderedRequests.get(0).pageNumber()).isEqualTo(new RenderRequest.PageNumber(2, 3));
    assertThat(renderedRequests.get(1).pageNumber()).isEqualTo(new RenderRequest.PageNumber(3, 3));
  }

  @Test
  void deletingASlideRerendersRemainingItemsBecauseTheTotalChanged() {
    givenStored(fourSlideCarouselPost());

    service.edit(command("zinc-dark", keep(0), keep(1), keep(2)));

    // Items 2 and 3 re-render because "of" changed from 4 to 3, even though neither one moved
    // position; the dropped fourth slide's key is deleted.
    assertThat(renderedRequests).hasSize(2);
    assertThat(deletedKeys).contains(K4);
  }

  @Test
  void aRetouchedSlideSurvivesEditsToOtherSlides() {
    givenStored(carouselPost(true)); // third slide has customImage = true

    InstagramPost saved = service.edit(command("zinc-dark",
        keep(0),
        edited(1, Map.of("headline", "Nuevas bravas", "body", "Con receta renovada")),
        keep(2)));

    assertThat(saved.slides().get(2).customImage()).isTrue();
    assertThat(saved.slides().get(2).imageKey()).isEqualTo(K3);
  }

  @Test
  void aDeckShrunkBelowTwoSlidesIsRefused() {
    givenStored(carouselPost(false));

    assertThatThrownBy(() -> service.edit(command("zinc-dark", keep(0))))
        .isInstanceOf(IllegalArgumentException.class);

    assertThat(renderedRequests).isEmpty();
  }

  @Test
  void paletteChangeRerendersEverySlide() {
    givenStored(carouselPost(false));

    service.edit(command("cream", keep(0), keep(1), keep(2)));

    assertThat(renderedRequests).hasSize(3);
  }

  @Test
  void aSourceIndexOutsideTheStoredDeckIsRefused() {
    givenStored(carouselPost(false));

    Command command = command("zinc-dark", keep(0), keep(1),
        new SlideEdit("carousel-item", Map.of("headline", "Extra", "body", "Fuera de rango"), 5));

    assertThatThrownBy(() -> service.edit(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sourceIndex");

    assertThat(renderedRequests).isEmpty();
  }

  @Test
  void aDuplicatedSourceIndexIsRefused() {
    // stored 3-item deck; the request points two requested slides at the same stored slide (1)
    // — one at its old position (kept, reusing K2) and one moved to a new position (re-rendered,
    // marking K2 superseded). Without this guard, the kept copy would end up pointing at a key
    // the edit itself just told the store to delete.
    givenStored(carouselPost(false));

    Command command = command("zinc-dark", keep(0), keep(1), keep(1));

    assertThatThrownBy(() -> service.edit(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sourceIndex");

    assertThat(renderedRequests).isEmpty();
    verify(storage, never()).delete(any());
  }


  @Test
  void editingAPhotoSlidesCopyRedrawsItAroundTheSamePicture() {
    // The bug this pins: the re-render used to go out with no photo at all, so an owner fixing a
    // typo got their illustrated card back as a bare one — and the orphaned picture stayed in the
    // bucket, unreferenced, forever.
    givenStored(photoCardPost());

    InstagramPost saved = service.edit(singleCommand(
        Map.of("headline", "Postre de temporada", "body", "Pide antes de las 11:30",
            "image_brief", "warm terracotta shapes, soft light"),
        "Hoy toca postre."));

    assertThat(renderedRequests).hasSize(1);
    assertThat(renderedRequests.get(0).photoDataUrl()).isEqualTo(expectedPhotoDataUrl());
    verify(storage).get(PHOTO_KEY);

    InstagramPost.Slide slide = saved.slides().get(0);
    assertThat(slide.photoKey()).isEqualTo(PHOTO_KEY);
    assertThat(slide.imageKey()).isNotEqualTo(PHOTO_RENDER_KEY);
    // Only the superseded composite is dropped: the picture is still referenced.
    assertThat(deletedKeys).containsExactly(PHOTO_RENDER_KEY);
  }

  @Test
  void aReorderedPhotoItemRerendersCarryingItsNewPageNumber() {
    // carousel-photo-item draws an "n/of" badge exactly like carousel-item does. Keying the
    // re-render decision off the plain item alone left a moved photo slide showing a stale badge.
    givenStored(photoCarouselPost());

    InstagramPost saved = service.edit(command("zinc-dark", keep(0), keep(2), keep(1)));

    assertThat(renderedRequests).hasSize(2);
    RenderRequest photoRender = renderedRequests.get(1);
    assertThat(photoRender.templateKey()).isEqualTo("carousel-photo-item");
    assertThat(photoRender.pageNumber()).isEqualTo(new RenderRequest.PageNumber(3, 3));
    assertThat(photoRender.photoDataUrl()).isEqualTo(expectedPhotoDataUrl());

    assertThat(saved.slides().get(2).templateKey()).isEqualTo("carousel-photo-item");
    assertThat(saved.slides().get(2).photoKey()).isEqualTo(PHOTO_K2);
    assertThat(deletedKeys).doesNotContain(PHOTO_K2);
  }

  @Test
  void switchingAPhotoSlideToATextTemplateDropsAndDeletesItsPicture() {
    givenStored(photoCardPost());

    InstagramPost saved = service.edit(new Command(
        OWNER, BOT_ID, POST_ID, "signal-green",
        List.of(new SlideEdit("offer-card",
            Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"), 0)),
        "Hoy toca postre.", List.of("#benicassim")));

    assertThat(saved.slides().get(0).photoKey()).isNull();
    assertThat(renderedRequests.get(0).photoDataUrl()).isNull();
    verify(storage, never()).get(any());
    // Nothing points at the picture any more, so it goes with the composite it drew — and only
    // once the new state is durable, like every other Lab delete.
    assertThat(deletedKeys).containsExactlyInAnyOrder(PHOTO_RENDER_KEY, PHOTO_KEY);
    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(PHOTO_KEY);
  }

  @Test
  void deletingAPhotoSlideDeletesItsPictureToo() {
    givenStored(photoCarouselPost());

    service.edit(command("zinc-dark", keep(0), keep(2)));

    assertThat(deletedKeys).contains(K2, PHOTO_K2);
  }

  @Test
  void aPostThatNeverFinishedGeneratingCannotBeEdited() {
    InstagramPost failed =
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW);
    failed.markGenerationFailed("gemini died");
    givenStored(failed);

    assertThatThrownBy(() -> service.edit(new Command(
            OWNER, BOT_ID, POST_ID, "signal-green",
            List.of(new SlideEdit("offer-card", Map.of("headline", "Hola"), null)),
            "cap", List.of())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("can no longer be edited");

    verify(renderer, never()).renderJpeg(any());
    verify(posts, never()).save(any());
  }

  @Test
  void aStillGeneratingPostCannotBeEdited() {
    givenStored(
        InstagramPost.generating(POST_ID, BOT_ID, "nota", false, DesignMode.TEMPLATE, NOW));

    assertThatThrownBy(() -> service.edit(new Command(
            OWNER, BOT_ID, POST_ID, "signal-green",
            List.of(new SlideEdit("offer-card", Map.of("headline", "Hola"), null)),
            "cap", List.of())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("can no longer be edited");

    verify(renderer, never()).renderJpeg(any());
    verify(posts, never()).save(any());
  }

  // ---------------------------------------------------------------------------------------
  // AI design mode. An AI-designed slide is a whole poster the image model composed, not copy
  // poured into one of our artboards — so editing its words is an in-place EDIT call on the
  // image it already has, and Chromium is never involved.
  // ---------------------------------------------------------------------------------------

  /** A real decodable image: the AI branch pushes every model response through
   *  {@link PostImageNormalizer}, which refuses bytes it cannot read. */
  private static byte[] solidPng(int r, int g, int b) {
    BufferedImage image = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
    Graphics2D g2 = image.createGraphics();
    try {
      g2.setColor(new Color(r, g, b));
      g2.fillRect(0, 0, 20, 20);
    } finally {
      g2.dispose();
    }
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  /** The bytes each stored AI slide's image resolves to, so a test can prove which one was
   *  handed to the model as the edit's reference. */
  private static final byte[] AI_IMAGE_1 = solidPng(255, 0, 0);
  private static final byte[] AI_IMAGE_2 = solidPng(0, 0, 255);

  /** A two-slide AI-designed deck: every slide is the {@code ai-design} template, whose
   *  {@code design_brief} is the composition instruction the model laid the poster out from. */
  private InstagramPost aiCarouselPost() {
    List<InstagramPost.Slide> slides = List.of(
        new InstagramPost.Slide("ai-design",
            Map.of("headline", "Bravas de la casa", "body", "Cada viernes",
                "design_brief", "bold poster, terracotta shapes, big type"), K1, false),
        new InstagramPost.Slide("ai-design",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes", "price", "6,50",
                "design_brief", "same poster system, hotter reds"), K2, false));
    return InstagramPost.rehydrate(
        POST_ID, BOT_ID, "zinc-dark", slides, "Hoy toca bravas.", List.of("#benicassim"), null,
        InstagramPostStatus.DRAFT, null, null, null, null, null, null, NOW, true, DesignMode.AI);
  }

  private void givenStoredAiDeck() {
    givenStored(aiCarouselPost());
    when(storage.get(K1)).thenReturn(AI_IMAGE_1);
    when(storage.get(K2)).thenReturn(AI_IMAGE_2);
    when(images.generate(any())).thenAnswer(inv -> {
      imageRequests.add(inv.getArgument(0));
      return new GeneratedImage(solidPng(1, 2, 3), "image/png");
    });
  }

  /** The stored second slide's fields with {@code overrides} applied — how an AI test says
   *  "only this field changed" without restating the rest. */
  private Map<String, String> aiFields(int sourceIndex, Map<String, String> overrides) {
    Map<String, String> fields = new HashMap<>(storedPost.slides().get(sourceIndex).fields());
    fields.putAll(overrides);
    return Map.copyOf(fields);
  }

  private Command aiCommand(String palette, SlideEdit... slides) {
    return new Command(
        OWNER, BOT_ID, POST_ID, palette, List.of(slides), "Hoy toca bravas.",
        List.of("#benicassim"));
  }

  @Test
  void editingAnAiHeadlineComposesAnEditCallOnTheCurrentImage() {
    givenStoredAiDeck();

    InstagramPost saved = service.edit(aiCommand("zinc-dark",
        keep(0),
        edited(1, aiFields(1, Map.of("headline", "Bravas infernales")))));

    assertThat(imageRequests).hasSize(1);
    ImageRequest request = imageRequests.get(0);
    assertThat(request.kind()).isEqualTo(Kind.EDIT);
    assertThat(request.brief()).isNull();
    assertThat(request.editInstruction())
        .contains("change the headline text to EXACTLY \"Bravas infernales\"")
        .endsWith("; keep everything else identical")
        // Only the headline moved: nothing else may be re-stated as a change.
        .doesNotContain("supporting text")
        .doesNotContain("price text")
        .doesNotContain("restyle the design");
    // The words the poster is allowed to render — the NEW copy, never the design brief.
    assertThat(request.exactText())
        .containsExactly("Bravas infernales", "Para los valientes", "6,50");
    // The reference is the slide's own current image, fetched back out of the store.
    assertThat(request.referenceImages()).hasSize(1);
    assertThat(request.referenceImages().get(0).bytes()).isEqualTo(AI_IMAGE_2);
    assertThat(request.referenceImages().get(0).mimeType()).isEqualTo("image/jpeg");
    verify(storage).get(K2);

    // Chromium has no artboard for an AI design — it must never be asked for one.
    verify(renderer, never()).renderJpeg(any());

    // The untouched slide keeps its object; the edited one supersedes its own.
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(K1);
    assertThat(saved.slides().get(1).imageKey()).isEqualTo("dailymenu/instagram-lab/b_1/p_1-s2-2.jpg");
    assertThat(saved.slides().get(1).fields().get("headline")).isEqualTo("Bravas infernales");
    assertThat(deletedKeys).containsExactly(K2);
  }

  @Test
  void changingTheDesignBriefRestyles() {
    givenStoredAiDeck();

    service.edit(aiCommand("zinc-dark",
        keep(0),
        edited(1, aiFields(1, Map.of("design_brief", "cool blue gradient, thin type")))));

    assertThat(imageRequests).hasSize(1);
    assertThat(imageRequests.get(0).editInstruction())
        .isEqualTo("restyle the design: cool blue gradient, thin type; "
            + "keep everything else identical");
  }

  @Test
  void aiCaptionOnlyEditsMakeNoImageCall() {
    givenStoredAiDeck();

    InstagramPost saved = service.edit(new Command(
        OWNER, BOT_ID, POST_ID, "zinc-dark", List.of(keep(0), keep(1)),
        "Nuevo texto de la publicacion", List.of("#benicassim")));

    assertThat(saved.caption()).isEqualTo("Nuevo texto de la publicacion");
    assertThat(imageRequests).isEmpty();
    verify(images, never()).generate(any());
    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
    verify(storage, never()).delete(any());
  }

  @Test
  void reorderingAnAiDeckChangesNoImage() {
    // There are no page numbers on an AI poster, so a reorder is pure bookkeeping.
    givenStoredAiDeck();

    InstagramPost saved = service.edit(aiCommand("zinc-dark", keep(1), keep(0)));

    assertThat(saved.slides().get(0).imageKey()).isEqualTo(K2);
    assertThat(saved.slides().get(1).imageKey()).isEqualTo(K1);
    assertThat(imageRequests).isEmpty();
    verify(storage, never()).upload(any());
    verify(storage, never()).delete(any());
  }

  @Test
  void aiPostsRefuseTemplateChangesPaletteChangesAndAddedSlides() {
    givenStoredAiDeck();

    Command templateChange = aiCommand("zinc-dark",
        keep(0),
        new SlideEdit("carousel-item",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes"), 1));
    assertThatThrownBy(() -> service.edit(templateChange))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("an AI post's slides cannot change template");

    Command paletteChange = aiCommand("cream", keep(0), keep(1));
    assertThatThrownBy(() -> service.edit(paletteChange))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("regenerate the design to change the palette");

    Command addedSlide = aiCommand("zinc-dark", keep(0), keep(1),
        new SlideEdit("ai-design",
            Map.of("headline", "Bravas nuevas", "design_brief", "third poster"), null));
    assertThatThrownBy(() -> service.edit(addedSlide))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("adding a slide to an AI post is not supported yet");

    // Not one of the three refusals may cost a model call, an upload or a save.
    verify(images, never()).generate(any());
    verify(renderer, never()).renderJpeg(any());
    verify(storage, never()).upload(any());
    verify(posts, never()).save(any());
  }

  @Test
  void anAiDeckShrunkBelowTwoSlidesIsRefused() {
    givenStoredAiDeck(); // carouselRequested = true

    assertThatThrownBy(() -> service.edit(aiCommand("zinc-dark", keep(0))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("slides");

    verify(images, never()).generate(any());
    verify(posts, never()).save(any());
  }

  @Test
  void anAiEditThatBreaksTheAiDesignFieldLimitsIsRefused() {
    givenStoredAiDeck();

    Command command = aiCommand("zinc-dark", keep(0),
        edited(1, aiFields(1, Map.of("headline", "x".repeat(61))))); // ai-design headline max is 60

    assertThatThrownBy(() -> service.edit(command))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("headline");

    verify(images, never()).generate(any());
    verify(posts, never()).save(any());
  }

  @Test
  void changingEveryAiFieldAtOnceComposesOneInstructionPerChange() {
    givenStoredAiDeck();

    service.edit(aiCommand("zinc-dark", keep(0), edited(1, aiFields(1, Map.of(
        "headline", "Bravas infernales",
        "body", "Solo para valientes",
        "price", "7,00",
        "design_brief", "cool blue gradient, thin type")))));

    assertThat(imageRequests).hasSize(1);
    assertThat(imageRequests.get(0).editInstruction()).isEqualTo(
        "change the headline text to EXACTLY \"Bravas infernales\"; "
            + "change the supporting text to EXACTLY \"Solo para valientes\"; "
            + "change the price text to EXACTLY \"7,00\"; "
            + "restyle the design: cool blue gradient, thin type; "
            + "keep everything else identical");
  }

  @Test
  void clearingAnAiFieldAsksForItsRemovalRatherThanAnEmptyQuote() {
    // An EXACTLY "" clause tells the model to draw an empty string; naming the removal tells it
    // to take the element off the poster, which is what an owner clearing the field meant.
    givenStoredAiDeck();

    service.edit(aiCommand("zinc-dark", keep(0), edited(1, aiFields(1, Map.of("body", "")))));

    assertThat(imageRequests).hasSize(1);
    assertThat(imageRequests.get(0).editInstruction())
        .isEqualTo("remove the supporting text; keep everything else identical");
    assertThat(imageRequests.get(0).editInstruction()).doesNotContain("EXACTLY");
    // The cleared field is not among the strings the poster may render, either.
    assertThat(imageRequests.get(0).exactText()).containsExactly("Bravas picantes", "6,50");
  }

  @Test
  void anOptionalAiFieldMovingBetweenBlankAndAbsentCostsNoImageCall() {
    // The stored first slide has no price at all. Sending it back as an empty string changes the
    // fields map without changing anything the model could see, so the poster must be kept —
    // while still storing the fields the owner actually sent.
    givenStoredAiDeck();
    Map<String, String> withBlankPrice = aiFields(0, Map.of("price", ""));

    InstagramPost saved = service.edit(aiCommand("zinc-dark",
        edited(0, withBlankPrice), keep(1)));

    verify(images, never()).generate(any());
    assertThat(imageRequests).isEmpty();
    verify(storage, never()).upload(any());
    verify(storage, never()).delete(any());
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(K1);
    assertThat(saved.slides().get(0).fields()).isEqualTo(withBlankPrice);
  }

  @Test
  void aRetouchedAiSlideSurvivesEditsToTheOtherSlide() {
    // Same guarantee the template path gives: an owner's own retouch is not collateral damage of
    // editing a different slide.
    List<InstagramPost.Slide> slides = List.of(
        new InstagramPost.Slide("ai-design",
            Map.of("headline", "Bravas de la casa", "body", "Cada viernes",
                "design_brief", "bold poster, terracotta shapes, big type"), K1, true),
        new InstagramPost.Slide("ai-design",
            Map.of("headline", "Bravas picantes", "body", "Para los valientes", "price", "6,50",
                "design_brief", "same poster system, hotter reds"), K2, false));
    givenStored(InstagramPost.rehydrate(
        POST_ID, BOT_ID, "zinc-dark", slides, "Hoy toca bravas.", List.of("#benicassim"), null,
        InstagramPostStatus.DRAFT, null, null, null, null, null, null, NOW, true, DesignMode.AI));
    when(storage.get(K2)).thenReturn(AI_IMAGE_2);
    when(images.generate(any())).thenReturn(new GeneratedImage(solidPng(1, 2, 3), "image/png"));

    InstagramPost saved = service.edit(aiCommand("zinc-dark",
        keep(0), edited(1, aiFields(1, Map.of("headline", "Bravas infernales")))));

    assertThat(saved.slides().get(0).imageKey()).isEqualTo(K1);
    assertThat(saved.slides().get(0).customImage()).isTrue();
    assertThat(deletedKeys).doesNotContain(K1);
  }

}
