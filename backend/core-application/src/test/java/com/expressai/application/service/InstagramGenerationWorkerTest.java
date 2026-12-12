package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.InstagramCreativeGateway;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.BotAssetRepository;
import com.expressai.application.port.out.BotDocumentStorageGateway;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.service.support.BotKnowledgeLoader;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.instagram.CarouselBrief;
import com.expressai.domain.instagram.CarouselBrief.SlideCopy;
import com.expressai.domain.instagram.CreativeBrief;
import com.expressai.domain.valuetype.BrandColors;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The asynchronous half of a generation: everything the owner's request thread no longer does. */
class InstagramGenerationWorkerTest {

  private static final Instant NOW = Instant.parse("2026-08-27T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private static final byte[] PNG = new byte[] {(byte) 0x89, 'P', 'N', 'G', 7, 7};
  private static final byte[] JPEG = new byte[] {1, 2, 3};

  private BotRepository bots;
  private InstagramPostRepository posts;
  private InstagramCreativeGateway creative;
  private InstagramCreativeRenderer renderer;
  private ImageGenerationGateway images;
  private StorageFake storage;
  // BotKnowledgeLoader is concrete (unmockable on this JDK), so it is real and driven through
  // its own mocked port — the same arrangement IngestIncomingInstagramMessageServiceTest uses.
  private BotAssetRepository botAssets;
  private BotKnowledgeLoader knowledge;
  private InstagramGenerationWorker worker;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    creative = mock(InstagramCreativeGateway.class);
    renderer = mock(InstagramCreativeRenderer.class);
    images = mock(ImageGenerationGateway.class);
    storage = new StorageFake();
    botAssets = mock(BotAssetRepository.class);
    when(botAssets.findDocumentsByBotId(any())).thenReturn(List.of());
    knowledge = new BotKnowledgeLoader(botAssets, mock(BotDocumentStorageGateway.class));
    Clock clock = () -> NOW;
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(generatingPost(false)));
    when(posts.findRecentPublished(any(), anyInt())).thenReturn(List.of());
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(renderer.renderJpeg(any())).thenReturn(JPEG);
    when(images.generate(any())).thenReturn(new GeneratedImage(PNG, "image/png"));
    worker = new InstagramGenerationWorker(
        bots, posts, creative, renderer, images, storage, knowledge,
        new AiDesignTextRepairService(images), clock);
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    bot.setInstagramConnection("ig_1", "casaejemplo", "token", NOW.plusSeconds(3600), NOW);
    return bot;
  }

  private static InstagramPost generatingPost(boolean carousel) {
    return InstagramPost.generating(
        POST_ID, BOT_ID, "empuja el postre", carousel, DesignMode.TEMPLATE, NOW);
  }

  private static InstagramPost aiGeneratingPost(boolean carousel) {
    return InstagramPost.generating(
        POST_ID, BOT_ID, "empuja el postre", carousel, DesignMode.AI, NOW);
  }

  private static final byte[] LOGO = new byte[] {9, 8, 7};

  private Bot botWithAvatar() {
    Bot bot = validBot();
    bot.changeAvatar("data:image/png;base64," + Base64.getEncoder().encodeToString(LOGO), NOW);
    return bot;
  }

  /** The row as the run left it. Every run now saves at least twice — once to stamp the moment
   *  work actually began, once for the outcome — so this reads the last save, not the only one. */
  private InstagramPost savedPost() {
    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts, atLeastOnce()).save(saved.capture());
    return saved.getValue();
  }

  private List<RenderRequest> renderRequests() {
    ArgumentCaptor<RenderRequest> requests = ArgumentCaptor.forClass(RenderRequest.class);
    verify(renderer, atLeastOnce()).renderJpeg(requests.capture());
    return requests.getAllValues();
  }

  private static final CreativeBrief PHOTO_CARD = new CreativeBrief(
      "photo-card", "signal-green",
      Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30",
          "image_brief", "warm terracotta shapes, soft light"),
      "Hoy toca postre.", List.of("#benicassim"));

  private static final CarouselBrief PHOTO_DECK = new CarouselBrief(
      "zinc-dark", List.of(
          new SlideCopy("carousel-cover", Map.of("headline", "Guía")),
          new SlideCopy("carousel-photo-item", Map.of(
              "headline", "Bravas", "body", "Con alioli", "image_brief", "smoky red texture")),
          new SlideCopy("carousel-photo-item", Map.of(
              "headline", "Croquetas", "body", "De jamón", "image_brief", "creamy beige waves")),
          new SlideCopy("carousel-cta", Map.of("headline", "Pide ya"))),
      "caption", List.of("#ana"));

  private static final CarouselBrief AI_DECK = new CarouselBrief(
      "zinc-dark", List.of(
          new SlideCopy("ai-design", Map.of(
              "headline", "Nuevo menú", "design_brief", "moody photo of a set table")),
          new SlideCopy("ai-design", Map.of(
              "headline", "Bravas", "price", "6,50€", "design_brief", "close up of croquettes")),
          new SlideCopy("ai-design", Map.of(
              "headline", "Pide ya", "design_brief", "closing cta poster"))),
      "caption ai", List.of("#ai"));

  /** A small solid-color, decodable PNG — {@link PostImageNormalizer#toPostJpeg} actually
   *  decodes the AI gateway's response, unlike the arbitrary {@link #PNG} magic bytes used for
   *  the DECORATIVE path, so the AI-mode tests need a real image. The color makes each slide's
   *  bytes distinguishable from the others when asserting the reference chain. */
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

  @Test
  void aSingleGenerationCompletesToDraft() {
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(saved.palette()).isEqualTo("signal-green");
    assertThat(saved.caption()).isEqualTo("Hoy toca postre.");
    assertThat(saved.slides()).hasSize(1);
    InstagramPost.Slide slide = saved.slides().get(0);
    assertThat(slide.templateKey()).isEqualTo("photo-card");
    assertThat(slide.imageKey()).isEqualTo("instagram-lab/b_1/p_1-s1-1.jpg");
    assertThat(slide.photoKey()).isEqualTo("instagram-lab/b_1/p_1-p1-1.png");
    assertThat(slide.customImage()).isFalse();
    // The brief round-trips to the composer: the owner edits the same words the image came from.
    assertThat(slide.fields()).containsEntry("image_brief", "warm terracotta shapes, soft light");

    // The render carried the generated photo inline, as a data URL of the stored bytes.
    RenderRequest render = renderRequests().get(0);
    assertThat(render.photoDataUrl()).isEqualTo(
        "data:image/png;base64," + Base64.getEncoder().encodeToString(PNG));
    assertThat(render.pageNumber()).isNull();
    assertThat(render.palette()).isEqualTo("signal-green");

    // Gemini was steered by the brief's own words and the palette's defining hexes.
    ArgumentCaptor<ImageRequest> image = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(image.capture());
    assertThat(image.getValue().brief()).isEqualTo("warm terracotta shapes, soft light");
    assertThat(image.getValue().paletteColors()).containsExactly("#25D366", "#052e16");

    assertThat(storage.deletedKeys).isEmpty();
  }

  @Test
  void aCarouselGenerationImagesEveryPhotoSlide() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(generatingPost(true)));
    when(creative.generateCarousel(any())).thenReturn(PHOTO_DECK);

    worker.run(POST_ID);

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(saved.slides()).hasSize(4);
    verify(creative, never()).generate(any());
    verify(images, times(2)).generate(any());

    assertThat(saved.slides().get(0).photoKey()).isNull();
    assertThat(saved.slides().get(1).photoKey()).isEqualTo("instagram-lab/b_1/p_1-p2-1.png");
    assertThat(saved.slides().get(2).photoKey()).isEqualTo("instagram-lab/b_1/p_1-p3-1.png");
    assertThat(saved.slides().get(3).photoKey()).isNull();
    assertThat(saved.slides().get(3).imageKey()).isEqualTo("instagram-lab/b_1/p_1-s4-1.jpg");

    List<RenderRequest> renders = renderRequests();
    assertThat(renders).hasSize(4);
    assertThat(renders.get(0).pageNumber()).isNull();
    assertThat(renders.get(1).pageNumber()).isEqualTo(new RenderRequest.PageNumber(2, 4));
    assertThat(renders.get(2).pageNumber()).isEqualTo(new RenderRequest.PageNumber(3, 4));
    assertThat(renders.get(3).pageNumber()).isNull();
    assertThat(renders.get(0).photoDataUrl()).isNull();
    assertThat(renders.get(1).photoDataUrl()).startsWith("data:image/png;base64,");
    assertThat(renders.get(3).photoDataUrl()).isNull();
  }

  @Test
  void anAiCarouselChainsStyleAndNormalizesEverySlide() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithAvatar()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(aiGeneratingPost(true)));
    when(creative.generateAiDesign(any(), eq(true))).thenReturn(AI_DECK);
    byte[] slide0 = solidPng(255, 0, 0);
    byte[] slide1 = solidPng(0, 255, 0);
    byte[] slide2 = solidPng(0, 0, 255);
    when(images.generate(any()))
        .thenReturn(new GeneratedImage(slide0, "image/png"))
        .thenReturn(new GeneratedImage(slide1, "image/png"))
        .thenReturn(new GeneratedImage(slide2, "image/png"));

    worker.run(POST_ID);

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(saved.slides()).hasSize(3);
    for (InstagramPost.Slide slide : saved.slides()) {
      assertThat(slide.templateKey()).isEqualTo("ai-design");
      assertThat(slide.photoKey()).isNull();
      assertThat(slide.customImage()).isFalse();
    }
    assertThat(saved.slides().get(0).imageKey()).isEqualTo("instagram-lab/b_1/p_1-s1-1.jpg");
    assertThat(saved.slides().get(1).imageKey()).isEqualTo("instagram-lab/b_1/p_1-s2-1.jpg");
    assertThat(saved.slides().get(2).imageKey()).isEqualTo("instagram-lab/b_1/p_1-s3-1.jpg");
    assertThat(saved.caption()).isEqualTo("caption ai");

    ArgumentCaptor<ImageRequest> requests = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images, times(3)).generate(requests.capture());
    List<ImageRequest> calls = requests.getAllValues();
    assertThat(calls).allMatch(r -> r.kind() == ImageGenerationGateway.Kind.DESIGN);

    // refs = [logo] on slide 1; [logo, previous RAW bytes] from slide 2 on.
    assertThat(calls.get(0).referenceImages()).hasSize(1);
    assertThat(calls.get(0).referenceImages().get(0).bytes()).isEqualTo(LOGO);
    assertThat(calls.get(1).referenceImages()).hasSize(2);
    assertThat(calls.get(1).referenceImages().get(0).bytes()).isEqualTo(LOGO);
    assertThat(calls.get(1).referenceImages().get(1).bytes()).isEqualTo(slide0);
    assertThat(calls.get(2).referenceImages()).hasSize(2);
    assertThat(calls.get(2).referenceImages().get(1).bytes()).isEqualTo(slide1);

    // exactText is headline (+price when present), never the design_brief.
    assertThat(calls.get(0).exactText()).containsExactly("Nuevo menú");
    assertThat(calls.get(0).exactText()).doesNotContain("moody photo of a set table");
    assertThat(calls.get(1).exactText()).containsExactly("Bravas", "6,50€");
    assertThat(calls.get(1).exactText()).doesNotContain("close up of croquettes");
    assertThat(calls.get(2).exactText()).containsExactly("Pide ya");
    assertThat(calls.get(2).exactText()).doesNotContain("closing cta poster");

    // Uploads are normalized JPEGs (magic bytes), captured by the storage fake.
    assertThat(storage.uploadedKeys).containsExactly(
        "instagram-lab/b_1/p_1-s1-1.jpg", "instagram-lab/b_1/p_1-s2-1.jpg",
        "instagram-lab/b_1/p_1-s3-1.jpg");
    for (String key : storage.uploadedKeys) {
      byte[] bytes = storage.get(key);
      assertThat(bytes[0] & 0xFF).isEqualTo(0xFF);
      assertThat(bytes[1] & 0xFF).isEqualTo(0xD8);
    }
  }

  @Test
  void anAiSingleIsAOneSlideDeckWithNoChaining() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithAvatar()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(aiGeneratingPost(false)));
    CarouselBrief single = new CarouselBrief("zinc-dark",
        List.of(new SlideCopy("ai-design", Map.of(
            "headline", "Solo", "design_brief", "single poster"))),
        "cap", List.of());
    when(creative.generateAiDesign(any(), eq(false))).thenReturn(single);
    when(images.generate(any())).thenReturn(new GeneratedImage(solidPng(1, 2, 3), "image/png"));

    worker.run(POST_ID);

    verify(images, times(1)).generate(any());
    ArgumentCaptor<ImageRequest> request = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(request.capture());
    assertThat(request.getValue().referenceImages()).hasSize(1);
    assertThat(request.getValue().referenceImages().get(0).bytes()).isEqualTo(LOGO);
    assertThat(savedPost().slides()).hasSize(1);
  }

  @Test
  void aBotWithoutAnAvatarSendsNoLogoReference() {
    // validBot() (the default fixture wired in setUp) has no avatar.
    when(posts.findById(POST_ID)).thenReturn(Optional.of(aiGeneratingPost(true)));
    when(creative.generateAiDesign(any(), anyBoolean())).thenReturn(AI_DECK);
    when(images.generate(any())).thenReturn(new GeneratedImage(solidPng(1, 2, 3), "image/png"));

    worker.run(POST_ID);

    ArgumentCaptor<ImageRequest> request = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images, atLeastOnce()).generate(request.capture());
    assertThat(request.getAllValues().get(0).referenceImages()).isEmpty();
  }

  @Test
  void aTemplateModePostNeverTouchesTheImageGatewayForDesign() {
    // designMode TEMPLATE fixture (the default generatingPost) — the existing photo-template
    // path still calls Gemini, but only ever for a DECORATIVE illustration, never DESIGN.
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    verify(creative, never()).generateAiDesign(any(), anyBoolean());
    ArgumentCaptor<ImageRequest> requests = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images, atLeastOnce()).generate(requests.capture());
    assertThat(requests.getAllValues())
        .noneMatch(r -> r.kind() == ImageGenerationGateway.Kind.DESIGN);
  }

  @Test
  void aiFailureCleansUpExactlyThisRunsUploads() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithAvatar()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(aiGeneratingPost(true)));
    when(creative.generateAiDesign(any(), eq(true))).thenReturn(AI_DECK);
    when(images.generate(any()))
        .thenReturn(new GeneratedImage(solidPng(9, 9, 9), "image/png"))
        .thenThrow(new IllegalStateException(
            "[Gemini] image generation failed: 500 from https://generativelanguage.googleapis.com"
                + "/v1beta/models/x?key=SECRET"));

    worker.run(POST_ID); // never throws

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(saved.slides()).isEmpty();
    assertThat(saved.failureReason()).isPresent();
    assertThat(saved.failureReason().get()).contains("[url]").doesNotContain("SECRET");
    // Everything this run put in the bucket came back out of it — exactly the first slide.
    assertThat(storage.uploadedKeys).containsExactly("instagram-lab/b_1/p_1-s1-1.jpg");
    assertThat(storage.deletedKeys).isEqualTo(storage.uploadedKeys);
  }

  @Test
  void aGeminiFailureFailsTheRowAndCleansUp() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(generatingPost(true)));
    when(creative.generateCarousel(any())).thenReturn(PHOTO_DECK);
    when(images.generate(any()))
        .thenReturn(new GeneratedImage(PNG, "image/png"))
        .thenThrow(new IllegalStateException(
            "[Gemini] image generation failed: 500 from https://generativelanguage.googleapis.com"
                + "/v1beta/models/x?key=SECRET"));

    worker.run(POST_ID); // never throws

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(saved.slides()).isEmpty();
    assertThat(saved.failureReason()).isPresent();
    assertThat(saved.failureReason().get()).contains("[url]").doesNotContain("SECRET");
    // Everything this run put in the bucket came back out of it.
    assertThat(storage.uploadedKeys).containsExactly("instagram-lab/b_1/p_1-p2-1.png");
    assertThat(storage.deletedKeys).isEqualTo(storage.uploadedKeys);
    verify(renderer, never()).renderJpeg(any());
  }

  @Test
  void aRenderFailureFailsTheRowAndDeletesThePhotosOfThisRun() {
    when(creative.generate(any())).thenReturn(PHOTO_CARD);
    when(renderer.renderJpeg(any())).thenThrow(new IllegalStateException("chromium died"));

    worker.run(POST_ID);

    assertThat(savedPost().status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(storage.uploadedKeys).containsExactly("instagram-lab/b_1/p_1-p1-1.png");
    assertThat(storage.deletedKeys).isEqualTo(storage.uploadedKeys);
  }

  @Test
  void anUploadFailureAfterAPhotoLandedDeletesBothTheSlideAndThePhotoObjects() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(generatingPost(true)));
    when(creative.generateCarousel(any())).thenReturn(PHOTO_DECK);
    // The two photos and the first two slide renders land; the third slide's upload fails.
    storage.failUploadAfter(4);

    worker.run(POST_ID);

    assertThat(savedPost().status()).isEqualTo(InstagramPostStatus.FAILED);
    assertThat(storage.uploadedKeys).containsExactly(
        "instagram-lab/b_1/p_1-p2-1.png", "instagram-lab/b_1/p_1-p3-1.png",
        "instagram-lab/b_1/p_1-s1-1.jpg", "instagram-lab/b_1/p_1-s2-1.jpg");
    assertThat(storage.deletedKeys).isEqualTo(storage.uploadedKeys);
  }

  @Test
  void aNonGeneratingRowIsIgnored() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(InstagramPost.draft(
        POST_ID, BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card", Map.of("headline", "Hola"),
            "instagram-lab/b_1/p_1-s1-1.jpg", false)),
        "cap", List.of(), null, NOW)));

    worker.run(POST_ID);

    verify(posts, never()).save(any());
    verifyNoInteractions(creative, renderer, images);
    assertThat(storage.uploadedKeys).isEmpty();
  }

  @Test
  void aMissingRowIsIgnored() {
    when(posts.findById(POST_ID)).thenReturn(Optional.empty());

    worker.run(POST_ID);

    verify(posts, never()).save(any());
    verifyNoInteractions(creative);
  }

  @Test
  void aRepositoryFailureLoadingTheRowNeverEscapes() {
    when(posts.findById(POST_ID)).thenThrow(new IllegalStateException("postgres died"));

    worker.run(POST_ID); // there is no row to record anything on — log and give up

    verify(posts, never()).save(any());
    verifyNoInteractions(creative);
  }

  @Test
  void aMissingBotFailsTheRowInsteadOfEscaping() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.empty());

    worker.run(POST_ID);

    assertThat(savedPost().status()).isEqualTo(InstagramPostStatus.FAILED);
    verifyNoInteractions(creative);
    assertThat(storage.uploadedKeys).isEmpty();
  }

  @Test
  void aPhotoTemplateWithoutABriefRendersWithoutAnImage() {
    when(creative.generate(any())).thenReturn(new CreativeBrief(
        "photo-card", "signal-green",
        Map.of("headline", "Postre nuevo", "body", "Pide antes de las 11:30"),
        "Hoy toca postre.", List.of()));

    worker.run(POST_ID);

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(saved.slides().get(0).photoKey()).isNull();
    assertThat(renderRequests().get(0).photoDataUrl()).isNull();
    verifyNoInteractions(images);
    assertThat(storage.uploadedKeys).containsExactly("instagram-lab/b_1/p_1-s1-1.jpg");
  }

  @Test
  void aPhotoTemplateWithGeminiRefusedStillRendersWithoutTheImage() {
    // No Gemini allowance or key: template designs go on, with the photo slot left empty.
    when(creative.generate(any())).thenReturn(new CreativeBrief(
        "photo-card", "signal-green",
        Map.of("headline", "Postre nuevo", "body", "Pide antes", "image_brief", "a cake"),
        "Hoy toca postre.", List.of()));
    when(images.generate(any())).thenThrow(
        new com.expressai.application.spend.SpendCapReachedException(
            "b_1", com.expressai.domain.enums.AiProvider.GEMINI));

    worker.run(POST_ID);

    InstagramPost saved = savedPost();
    assertThat(saved.status()).isEqualTo(InstagramPostStatus.DRAFT);
    assertThat(saved.slides().get(0).photoKey()).isNull();
    assertThat(renderRequests().get(0).photoDataUrl()).isNull();
  }

  @Test
  void aNonPhotoTemplateNeverCallsGeminiEvenWithABrief() {
    // A stray image_brief on a template that has no photo slot must not spend a generation.
    when(creative.generate(any())).thenReturn(new CreativeBrief(
        "offer-card", "signal-green",
        Map.of("headline", "Postre nuevo", "body", "Pide ya", "image_brief", "warm shapes"),
        "cap", List.of()));

    worker.run(POST_ID);

    assertThat(savedPost().status()).isEqualTo(InstagramPostStatus.DRAFT);
    verifyNoInteractions(images);
  }

  @Test
  void theBrandPaletteSteersGeminiWithTheBotsOwnColours() {
    Bot bot = validBot();
    bot.setBrandColors(BrandColors.of("#0F172A", "#F8FAFC", "#25D366"), NOW);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(creative.generate(any())).thenReturn(new CreativeBrief(
        "photo-card", "brand",
        Map.of("headline", "Hola", "body", "Qué tal", "image_brief", "soft waves"),
        "cap", List.of()));

    worker.run(POST_ID);

    ArgumentCaptor<ImageRequest> image = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(image.capture());
    assertThat(image.getValue().paletteColors())
        .containsExactly("#0f172a", "#f8fafc", "#25d366");
    // …and the render still gets the strict three-key brand map it validates.
    assertThat(renderRequests().get(0).brandColors())
        .containsEntry("background", "#0f172a")
        .containsEntry("text", "#f8fafc")
        .containsEntry("accent", "#25d366");
  }

  @Test
  void aFailureToSaveTheCompletedPostNeverEscapes() {
    when(creative.generate(any())).thenReturn(PHOTO_CARD);
    // The first save is the start-of-work stamp and must succeed, or the run never gets as far as
    // the completed post this test is about; the second one — the outcome — is the one that dies.
    when(posts.save(any()))
        .thenAnswer(i -> i.getArgument(0))
        .thenThrow(new IllegalStateException("postgres died"));

    worker.run(POST_ID); // the sweeper is the net; nothing escapes here

    verify(posts, times(2)).save(any());
    // A save that may or may not have committed must not have its objects deleted underneath it.
    assertThat(storage.deletedKeys).isEmpty();
  }

  @Test
  void theGenerationClockRestartsWhenTheWorkerActuallyPicksTheRowUp() {
    // The row is stamped at creation, which is also when it was queued. A burst can leave it in
    // the executor's queue for minutes doing nothing, and the stuck-row sweeper was charging that
    // wait against the run — so it could fail a generation out that had barely started.
    Instant pickedUp = NOW.plus(Duration.ofMinutes(4));
    worker = new InstagramGenerationWorker(
        bots, posts, creative, renderer, images, storage, knowledge,
        new AiDesignTextRepairService(images), () -> pickedUp);
    when(creative.generate(any())).thenReturn(PHOTO_CARD);
    // Read at save time: the captor would only ever show the final state of the one mutable row.
    List<Optional<Instant>> stampAtEachSave = new ArrayList<>();
    when(posts.save(any())).thenAnswer(i -> {
      InstagramPost saving = i.getArgument(0);
      stampAtEachSave.add(saving.generationStartedAt());
      return saving;
    });

    worker.run(POST_ID);

    assertThat(stampAtEachSave).hasSize(2);
    assertThat(stampAtEachSave.get(0)).contains(pickedUp);
  }

  @Test
  void theOwnerNoteAndTheBotsContextReachTheModel() {
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    ArgumentCaptor<InstagramCreativeGateway.BriefRequest> request =
        ArgumentCaptor.forClass(InstagramCreativeGateway.BriefRequest.class);
    verify(creative).generate(request.capture());
    assertThat(request.getValue().ownerNote()).isEqualTo("empuja el postre");
    assertThat(request.getValue().botName()).isEqualTo("Casa Ejemplo");
    assertThat(request.getValue().contactChannel()).contains("Instagram @casaejemplo");
  }

  @Test
  void theOwnersDesignNoteRidesTheBriefRequest() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(InstagramPost.generating(
        POST_ID, BOT_ID, "empuja el postre", "minimalista, fondo negro", false,
        DesignMode.AI, NOW)));
    when(creative.generateAiDesign(any(), eq(false))).thenReturn(new CarouselBrief("zinc-dark",
        List.of(new SlideCopy("ai-design", Map.of(
            "headline", "Solo", "design_brief", "single poster"))),
        "cap", List.of()));
    when(images.generate(any())).thenReturn(new GeneratedImage(solidPng(1, 2, 3), "image/png"));

    worker.run(POST_ID);

    ArgumentCaptor<InstagramCreativeGateway.BriefRequest> request =
        ArgumentCaptor.forClass(InstagramCreativeGateway.BriefRequest.class);
    verify(creative).generateAiDesign(request.capture(), eq(false));
    assertThat(request.getValue().designNote()).isEqualTo("minimalista, fondo negro");
  }

  @Test
  void aNotelessGenerationCarriesTheBusinessMaterialSoTheModelFindsItsOwnAngle() {
    when(posts.findById(POST_ID)).thenReturn(Optional.of(InstagramPost.generating(
        POST_ID, BOT_ID, null, false, DesignMode.TEMPLATE, NOW)));
    when(botAssets.findDocumentsByBotId(BOT_ID)).thenReturn(List.of(
        com.expressai.domain.entity.BotAsset.createDocument(
            com.expressai.domain.id.BotAssetId.of("a_1"), BOT_ID, OWNER, "menu",
            new com.expressai.domain.valuetype.DocumentAssetData(
                "docs/menu.txt", "https://cdn.test/menu.txt", "text/plain", 44, "menu.txt",
                "Paella de marisco los jueves. Postre casero."),
            NOW)));
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    ArgumentCaptor<InstagramCreativeGateway.BriefRequest> request =
        ArgumentCaptor.forClass(InstagramCreativeGateway.BriefRequest.class);
    verify(creative).generate(request.capture());
    assertThat(request.getValue().businessMaterial())
        .contains("menu.txt")
        .contains("Paella de marisco los jueves");
  }

  @Test
  void aGenerationWithANoteLoadsNoBusinessMaterial() {
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    verifyNoInteractions(botAssets);
    ArgumentCaptor<InstagramCreativeGateway.BriefRequest> request =
        ArgumentCaptor.forClass(InstagramCreativeGateway.BriefRequest.class);
    verify(creative).generate(request.capture());
    assertThat(request.getValue().businessMaterial()).isNull();
  }

  @Test
  void recentPublishedHeadlinesAndStylesReachTheModelSoItDoesNotRepeatItself() {
    InstagramPost first = InstagramPost.draft(
        InstagramPostId.of("p_prev_1"), BOT_ID, "signal-green",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Menu especial de verano", "body", "Ven a probarlo"),
            "instagram-lab/b_1/p_prev_1-s1-1.jpg", false)),
        "cap", List.of(), null, NOW.minusSeconds(86400));
    InstagramPost second = InstagramPost.draft(
        InstagramPostId.of("p_prev_2"), BOT_ID, "zinc-dark",
        List.of(new InstagramPost.Slide("quote-card", Map.of("headline", "Gracias Benicassim"),
            "instagram-lab/b_1/p_prev_2-s1-1.jpg", false)),
        "cap2", List.of(), null, NOW.minusSeconds(43200));
    when(posts.findRecentPublished(BOT_ID, 5)).thenReturn(List.of(first, second));
    when(creative.generate(any())).thenReturn(PHOTO_CARD);

    worker.run(POST_ID);

    ArgumentCaptor<InstagramCreativeGateway.BriefRequest> request =
        ArgumentCaptor.forClass(InstagramCreativeGateway.BriefRequest.class);
    verify(creative).generate(request.capture());
    assertThat(request.getValue().recentHeadlines())
        .containsExactly("Menu especial de verano", "Gracias Benicassim");
    assertThat(request.getValue().recentStyles())
        .containsExactly("offer-card/signal-green", "quote-card/zinc-dark");
  }

  /** A recording object store: keeps the bytes so {@code get} can hand them back as a data URL,
   *  and remembers exactly what this run uploaded and deleted. */
  private static final class StorageFake implements ObjectStorageGateway {

    private final Map<String, byte[]> objects = new LinkedHashMap<>();
    private final List<String> uploadedKeys = new ArrayList<>();
    private final List<String> deletedKeys = new ArrayList<>();
    private int failUploadAfter = Integer.MAX_VALUE;

    void failUploadAfter(int successfulUploads) {
      this.failUploadAfter = successfulUploads;
    }

    @Override
    public StoredObject upload(StoredObjectRequest request) {
      if (uploadedKeys.size() >= failUploadAfter) {
        throw new IllegalStateException("s3 died");
      }
      objects.put(request.keySuffix(), request.bytes());
      uploadedKeys.add(request.keySuffix());
      return new StoredObject(request.keySuffix(), "https://ignored/" + request.keySuffix());
    }

    @Override
    public String presignGet(String key, Duration ttl) {
      throw new UnsupportedOperationException("the worker never presigns");
    }

    @Override
    public byte[] get(String key) {
      byte[] bytes = objects.get(key);
      if (bytes == null) {
        throw new IllegalStateException("no object stored at " + key);
      }
      return bytes;
    }

    @Override
    public void delete(String key) {
      deletedKeys.add(key);
      objects.remove(key);
    }
  }
}
