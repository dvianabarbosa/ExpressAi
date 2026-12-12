package com.expressai.application.service;

import com.expressai.application.port.in.RegenerateSlideDesignUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ImageGenerationGateway;
import com.expressai.application.port.out.ImageGenerationGateway.GeneratedImage;
import com.expressai.application.port.out.ImageGenerationGateway.ImageRequest;
import com.expressai.application.port.out.ImageGenerationGateway.InputImage;
import com.expressai.application.port.out.ImageGenerationGateway.Kind;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.InstagramPost.Slide;
import com.expressai.domain.enums.DesignMode;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Regenerates one AI-designed slide's poster from scratch — the sibling of {@link
 *  RegenerateSlidePhotoService} for an AI ({@link DesignMode#AI}) post: same guards, same
 *  save-then-delete of the superseded key, same shared generation counter, but the model call is
 *  a from-scratch {@link Kind#DESIGN} composition rather than a decorative illustration behind a
 *  template.
 *
 *  <p>Deliberately does not chain off the deck's other slides the way {@link
 *  InstagramGenerationWorker#generateAiDesignInto} does at generation time: a regenerate is a
 *  fresh take on this one slide, steered only by the bot's logo (when it has one) and the slide's
 *  own {@code design_brief} — reusing a neighbour's image as a style reference would tie this
 *  slide's redo to whatever the neighbour happened to look like at that moment, defeating the
 *  point of asking for a different result.
 *
 *  <p>Deliberately spends no quota and consults no daily cap: this action is priced as part of
 *  the generation the post already paid for, not a new one — see {@code InstagramLabQuotas}. */
@Service
public final class RegenerateSlideDesignService implements RegenerateSlideDesignUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final ImageGenerationGateway images;
  private final ObjectStorageGateway storage;
  private final AiDesignTextRepairService textRepair;

  public RegenerateSlideDesignService(
      BotRepository bots, InstagramPostRepository posts, ImageGenerationGateway images,
      ObjectStorageGateway storage, AiDesignTextRepairService textRepair) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.images = Objects.requireNonNull(images, "images");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.textRepair = Objects.requireNonNull(textRepair, "textRepair");
  }

  @Override
  public InstagramPost regenerate(Command command) {
    try (var spend = SpendAttribution.forBot(command.botId().value())) {
      return regenerateUnscoped(command);
    }
  }

  private InstagramPost regenerateUnscoped(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }

    InstagramPostId postId = command.postId();
    InstagramPost post = posts.findById(postId)
        .orElseThrow(() -> new IllegalArgumentException("Instagram post not found: " + postId));
    // Never trust the {botId, postId} pair handed in from the path.
    if (!post.botId().equals(botId)) {
      throw new IllegalArgumentException(
          "Instagram post " + postId + " does not belong to bot " + botId);
    }
    // Checked before spending an image-model call: a doomed regeneration must not cost anything
    // before the entity itself refuses the mutation.
    if (!post.isEditable()) {
      throw new IllegalStateException(
          "an Instagram post in " + post.status() + " can no longer be edited");
    }
    if (post.designMode() != DesignMode.AI) {
      throw new IllegalArgumentException(
          "Instagram post " + postId + " is not an AI-designed post — there is no design to "
              + "regenerate; edit its slide instead");
    }

    int slideIndex = command.slideIndex();
    List<Slide> slides = post.slides();
    if (slideIndex < 0 || slideIndex >= slides.size()) {
      throw new IllegalArgumentException(
          "slide index " + slideIndex + " is out of range for a post with "
              + slides.size() + " slides");
    }
    Slide slide = slides.get(slideIndex);
    String brief = slide.fields().get("design_brief");
    if (brief == null || brief.isBlank()) {
      throw new IllegalArgumentException(
          "write a design direction first — slide " + slideIndex + " has none to regenerate from");
    }

    List<String> paletteHexes = InstagramSlideRenderSupport.paletteHexesFor(post.palette(), bot);
    InputImage logo = InstagramSlideRenderSupport.avatarInput(bot);
    // No previous-slide chaining on a regenerate — see this class's javadoc.
    List<InputImage> referenceImages = logo == null ? List.of() : List.of(logo);
    List<String> exactText = InstagramSlideRenderSupport.exactTextOf(slide.fields());
    GeneratedImage image = images.generate(new ImageRequest(
        Kind.DESIGN, exactText, brief, null,
        paletteHexes, referenceImages));
    // Proofread-and-repair before storing — same pass every AI generation gets.
    image = textRepair.withVerifiedText(image, exactText);
    byte[] jpeg = PostImageNormalizer.toPostJpeg(image.bytes());

    List<String> currentKeys = new ArrayList<>();
    for (Slide s : slides) {
      currentKeys.add(s.imageKey());
      if (s.photoKey() != null) {
        currentKeys.add(s.photoKey());
      }
    }
    int generation = InstagramImageKeys.nextGeneration(currentKeys);
    StoredObject stored = storage.upload(new StoredObjectRequest(jpeg, "image/jpeg",
        InstagramImageKeys.slideKeySuffix(botId, postId, slideIndex + 1, generation)));
    // customImage stays false: this is still the model's own composition of its own brief.
    Slide next = slide.withImage(stored.key(), false);

    List<Slide> nextSlides = new ArrayList<>(slides);
    nextSlides.set(slideIndex, next);
    String oldImageKey = slide.imageKey();
    post.replaceSlides(post.palette(), nextSlides);
    InstagramPost saved = posts.save(post);
    // Best-effort, and only after the new state is durable — see ReplaceSlidePhotoService.
    storage.delete(oldImageKey);
    return saved;
  }

}
