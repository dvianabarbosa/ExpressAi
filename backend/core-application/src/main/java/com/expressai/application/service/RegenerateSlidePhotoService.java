package com.expressai.application.service;

import com.expressai.application.port.in.RegenerateSlidePhotoUseCase;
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
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.InstagramPost.Slide;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.instagram.InstagramTemplates;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Regenerates one slide's source photo from its already-stored {@code image_brief} — a fresh
 *  Gemini illustration for the same words, then a re-render, without the owner re-typing
 *  anything. The sibling of {@link ReplaceSlidePhotoService} that spends a Gemini call instead of
 *  taking an upload; everything past "where the new photo comes from" is identical, down to the
 *  shared generation counter and the best-effort deletes of the superseded keys.
 *
 *  <p>Deliberately spends no quota and consults no daily cap: this action is priced as part of
 *  the generation the post already paid for, not a new one — see {@code InstagramLabQuotas}. */
@Service
public final class RegenerateSlidePhotoService implements RegenerateSlidePhotoUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final InstagramCreativeRenderer renderer;
  private final ImageGenerationGateway images;
  private final ObjectStorageGateway storage;

  public RegenerateSlidePhotoService(
      BotRepository bots, InstagramPostRepository posts, InstagramCreativeRenderer renderer,
      ImageGenerationGateway images, ObjectStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.renderer = Objects.requireNonNull(renderer, "renderer");
    this.images = Objects.requireNonNull(images, "images");
    this.storage = Objects.requireNonNull(storage, "storage");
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
    // Checked before spending a Gemini call or a Chromium render: a doomed regeneration must not
    // cost either before the entity itself refuses the mutation.
    if (!post.isEditable()) {
      throw new IllegalStateException(
          "an Instagram post in " + post.status() + " can no longer be edited");
    }

    int slideIndex = command.slideIndex();
    List<Slide> slides = post.slides();
    if (slideIndex < 0 || slideIndex >= slides.size()) {
      throw new IllegalArgumentException(
          "slide index " + slideIndex + " is out of range for a post with "
              + slides.size() + " slides");
    }
    Slide slide = slides.get(slideIndex);
    if (!InstagramTemplates.isPhotoTemplate(slide.templateKey())) {
      throw new IllegalArgumentException(
          "slide " + slideIndex + " uses template " + slide.templateKey()
              + ", which has no photo to regenerate");
    }
    String imageBrief = slide.fields().get(InstagramGenerationWorker.FIELD_IMAGE_BRIEF);
    if (imageBrief == null || imageBrief.isBlank()) {
      throw new IllegalArgumentException(
          "write an image brief first — slide " + slideIndex + " has none to regenerate from");
    }

    List<String> paletteHexes = InstagramSlideRenderSupport.paletteHexesFor(post.palette(), bot);
    GeneratedImage image = images.generate(ImageRequest.decorative(imageBrief, paletteHexes));
    String mime = InstagramSlideRenderSupport.normalizeMime(image.mimeType());

    List<String> currentKeys = new ArrayList<>();
    for (Slide s : slides) {
      currentKeys.add(s.imageKey());
      if (s.photoKey() != null) {
        currentKeys.add(s.photoKey());
      }
    }
    int generation = InstagramImageKeys.nextGeneration(currentKeys);
    String extension = InstagramSlideRenderSupport.extensionFor(mime);
    StoredObject photoStored = storage.upload(new StoredObjectRequest(image.bytes(), mime,
        InstagramImageKeys.photoKeySuffix(botId, postId, slideIndex + 1, generation, extension)));

    Slide withPhoto = slide.withPhoto(photoStored.key());
    RenderRequest.PageNumber page = InstagramSlideRenderSupport.declaresPageNumber(slide.templateKey())
        ? new RenderRequest.PageNumber(slideIndex + 1, slides.size()) : null;
    Map<String, String> brandColors = InstagramSlideRenderSupport.brandColorsFor(post.palette(), bot);
    String photoDataUrl = InstagramSlideRenderSupport.dataUrl(mime, image.bytes());
    byte[] jpeg = renderer.renderJpeg(new RenderRequest(
        withPhoto.templateKey(), post.palette(), withPhoto.fields(), bot.avatarUrl().orElse(null),
        brandColors, page, photoDataUrl));
    StoredObject renderStored = storage.upload(new StoredObjectRequest(jpeg, "image/jpeg",
        InstagramImageKeys.slideKeySuffix(botId, postId, slideIndex + 1, generation)));
    // customImage stays false: this is still the model's own template rendering its own brief.
    Slide next = withPhoto.withImage(renderStored.key(), false);

    List<Slide> nextSlides = new ArrayList<>(slides);
    nextSlides.set(slideIndex, next);
    String oldPhotoKey = slide.photoKey();
    String oldImageKey = slide.imageKey();
    post.replaceSlides(post.palette(), nextSlides);
    InstagramPost saved = posts.save(post);
    // Best-effort, and only after the new state is durable — see ReplaceSlidePhotoService.
    if (oldPhotoKey != null) {
      storage.delete(oldPhotoKey);
    }
    storage.delete(oldImageKey);
    return saved;
  }
}
