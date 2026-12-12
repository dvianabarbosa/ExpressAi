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

import com.expressai.application.port.in.RegenerateSlideDesignUseCase.Command;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class RegenerateSlideDesignServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-27T09:00:00Z");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");
  private static final InstagramPostId POST_ID = InstagramPostId.of("p_1");

  private static final String KEY_0 = "dailymenu/instagram-lab/b_1/p_1-s1-1.jpg";
  private static final String KEY_1 = "dailymenu/instagram-lab/b_1/p_1-s2-1.jpg";

  private static final byte[] JPEG = solidPng(255, 0, 0);
  private static final byte[] LOGO = solidPng(0, 0, 255);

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

  private BotRepository bots;
  private InstagramPostRepository posts;
  private ImageGenerationGateway images;
  private ObjectStorageGateway storage;
  private RegenerateSlideDesignService service;
  private InstagramPost post;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    posts = mock(InstagramPostRepository.class);
    images = mock(ImageGenerationGateway.class);
    storage = mock(ObjectStorageGateway.class);
    post = existingAiPost();
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(validBot()));
    when(posts.findById(POST_ID)).thenReturn(Optional.of(post));
    when(posts.save(any())).thenAnswer(i -> i.getArgument(0));
    when(images.generate(any())).thenReturn(new GeneratedImage(JPEG, "image/jpeg"));
    when(storage.upload(any())).thenAnswer(i -> {
      StoredObjectRequest req = i.getArgument(0);
      return new StoredObject("dailymenu/" + req.keySuffix(), "https://bucket/" + req.keySuffix());
    });
    service = new RegenerateSlideDesignService(bots, posts, images, storage,
        new AiDesignTextRepairService(images));
  }

  private Bot validBot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "sharp, fast, pro", NOW);
    bot.setCapabilities(List.of(Bot.CAPABILITY_INSTAGRAM_LAB), NOW);
    return bot;
  }

  private Bot botWithLogo() {
    Bot bot = validBot();
    bot.changeAvatar("data:image/png;base64," + Base64.getEncoder().encodeToString(LOGO), NOW);
    return bot;
  }

  private InstagramPost existingAiPost() {
    return InstagramPost.rehydrate(
        POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("ai-design", Map.of("headline", "Guía",
                "design_brief", "bold poster, terracotta shapes"), KEY_0, false),
            new InstagramPost.Slide("ai-design",
                Map.of("headline", "Bravas", "body", "Con alioli", "price", "5€",
                    "design_brief", "close up of croquettes"),
                KEY_1, false)),
        "cap", List.of(), null, InstagramPostStatus.DRAFT, null, null, null, null, null, null,
        NOW, true, DesignMode.AI);
  }

  private InstagramPost savedPost() {
    ArgumentCaptor<InstagramPost> saved = ArgumentCaptor.forClass(InstagramPost.class);
    verify(posts).save(saved.capture());
    return saved.getValue();
  }

  @Test
  void regenerationUsesTheStoredDesignBriefAndExactTextWithNoChaining() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    ArgumentCaptor<ImageRequest> request = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(request.capture());
    ImageRequest sent = request.getValue();
    assertThat(sent.kind()).isEqualTo(Kind.DESIGN);
    assertThat(sent.brief()).isEqualTo("close up of croquettes");
    assertThat(sent.exactText()).containsExactly("Bravas", "Con alioli", "5€");
    assertThat(sent.editInstruction()).isNull();
    // No previous-slide reference: a regenerate composes independently of the deck's other
    // slides, unlike generation's style chain.
    assertThat(sent.referenceImages()).isEmpty();
    assertThat(sent.paletteColors()).containsExactly("#09090b", "#25D366");

    InstagramPost saved = savedPost();
    assertThat(saved.slides().get(1).imageKey()).isNotEqualTo(KEY_1);
    assertThat(saved.slides().get(1).customImage()).isFalse();
    // Copy is untouched — only the picture changed.
    assertThat(saved.slides().get(1).fields()).isEqualTo(post.slides().get(1).fields());
    // Untouched neighbour.
    assertThat(saved.slides().get(0).imageKey()).isEqualTo(KEY_0);
  }

  @Test
  void theBotsLogoRidesAsTheOnlyReferenceImageWhenPresent() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(botWithLogo()));

    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    ArgumentCaptor<ImageRequest> request = ArgumentCaptor.forClass(ImageRequest.class);
    verify(images).generate(request.capture());
    assertThat(request.getValue().referenceImages()).hasSize(1);
    assertThat(request.getValue().referenceImages().get(0).bytes()).isEqualTo(LOGO);
  }

  @Test
  void theGenerationCounterAdvancesFromTheHighestExistingKey() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    ArgumentCaptor<StoredObjectRequest> upload = ArgumentCaptor.forClass(StoredObjectRequest.class);
    verify(storage).upload(upload.capture());
    assertThat(upload.getValue().keySuffix()).isEqualTo("instagram-lab/b_1/p_1-s2-2.jpg");
  }

  @Test
  void theOldImageIsDeletedOnlyAfterSave() {
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));

    InOrder order = inOrder(posts, storage);
    order.verify(posts).save(any());
    order.verify(storage).delete(KEY_1);
  }

  @Test
  void aSlideWithoutADesignBriefIsRefused() {
    InstagramPost noBrief = InstagramPost.rehydrate(
        POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("ai-design", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("ai-design", Map.of("headline", "Bravas"), KEY_1, false)),
        "cap", List.of(), null, InstagramPostStatus.DRAFT, null, null, null, null, null, null,
        NOW, true, DesignMode.AI);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(noBrief));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("design direction");
    verifyNoInteractions(images);
    verify(posts, never()).save(any());
  }

  @Test
  void aBlankDesignBriefIsAlsoRefused() {
    InstagramPost blankBrief = InstagramPost.rehydrate(
        POST_ID, BOT_ID, "zinc-dark",
        List.of(
            new InstagramPost.Slide("ai-design", Map.of("headline", "Guía"), KEY_0, false),
            new InstagramPost.Slide("ai-design",
                Map.of("headline", "Bravas", "design_brief", "   "), KEY_1, false)),
        "cap", List.of(), null, InstagramPostStatus.DRAFT, null, null, null, null, null, null,
        NOW, true, DesignMode.AI);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(blankBrief));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(images);
  }

  @Test
  void aTemplatePostIsRefused() {
    InstagramPost templatePost = InstagramPost.draft(
        POST_ID, BOT_ID, "zinc-dark",
        List.of(new InstagramPost.Slide("offer-card",
            Map.of("headline", "Guía", "body", "texto"), KEY_0, false)),
        "cap", List.of(), null, NOW);
    when(posts.findById(POST_ID)).thenReturn(Optional.of(templatePost));

    assertThatThrownBy(() -> service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 0)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(images);
    verify(posts, never()).save(any());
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

  @Test
  void regenerationSpendsNoQuota() {
    // No quota port is even wired into the service — this test documents that guarantee by
    // construction: the constructor above takes no InstagramLabQuotas collaborator at all.
    service.regenerate(new Command(OWNER, BOT_ID, POST_ID, 1));
    verify(posts, times(1)).save(any());
  }
}
