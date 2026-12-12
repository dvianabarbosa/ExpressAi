package com.expressai.application.service;

import com.expressai.application.port.in.ReplaceSlidePhotoUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramCreativeRenderer;
import com.expressai.application.port.out.InstagramCreativeRenderer.RenderRequest;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.InstagramPost.Slide;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.instagram.InstagramTemplates;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Service;

/** Replaces one slide's <em>source photo</em> with an owner upload and re-renders just that slide
 *  from it — the illustrated-post sibling of {@link ReplaceInstagramPostImageService}, which
 *  swaps the whole rendered composite instead.
 *
 *  <p>Only legal on a photo-template slide: the template's {@code image_brief}-driven artboard is
 *  what actually draws the picture, so a slide with no photo slot has nothing for an upload to
 *  land on. The photo and the render it drives share one generation — {@link
 *  InstagramImageKeys#nextGeneration} over the union of every current {@code imageKey} and {@code
 *  photoKey} in the post — so a fresh photo can never collide with a key an already-issued
 *  presigned URL points at. Both superseded keys (the old photo, and the old render) are deleted
 *  best-effort only after the new state is durable, mirroring every other Lab mutation. */
@Service
public final class ReplaceSlidePhotoService implements ReplaceSlidePhotoUseCase {

  /** Meta's documented ceiling for a published image — the same cap the retouch path enforces. */
  static final int MAX_PHOTO_BYTES = 8 * 1024 * 1024;

  /** The renderer draws the artboard around whatever the owner hands it; a photo shorter than
   *  this on its short side would visibly upscale inside the frame the templates were designed
   *  for. Checked as a minimum, not an exact match — unlike a retouch, Chromium re-encodes this
   *  photo into the composite, so its own aspect ratio is not the artboard's. */
  static final int MIN_SHORT_SIDE = 1080;

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final InstagramCreativeRenderer renderer;
  private final ObjectStorageGateway storage;

  public ReplaceSlidePhotoService(
      BotRepository bots, InstagramPostRepository posts, InstagramCreativeRenderer renderer,
      ObjectStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.renderer = Objects.requireNonNull(renderer, "renderer");
    this.storage = Objects.requireNonNull(storage, "storage");
  }

  @Override
  public InstagramPost replace(Command command) {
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
    // Checked before validating or uploading: a doomed replace must not spend an S3 upload or a
    // Chromium render before the entity itself refuses the mutation.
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
              + ", which has no photo to replace");
    }

    byte[] bytes = command.bytes();
    String mime = requireJpegOrPng(bytes);
    requireSizeCap(bytes);
    requireMinShortSide(bytes);

    List<String> currentKeys = new ArrayList<>();
    for (Slide s : slides) {
      currentKeys.add(s.imageKey());
      if (s.photoKey() != null) {
        currentKeys.add(s.photoKey());
      }
    }
    int generation = InstagramImageKeys.nextGeneration(currentKeys);
    String extension = InstagramSlideRenderSupport.extensionFor(mime);
    StoredObject photoStored = storage.upload(new StoredObjectRequest(bytes, mime,
        InstagramImageKeys.photoKeySuffix(botId, postId, slideIndex + 1, generation, extension)));

    Slide withPhoto = slide.withPhoto(photoStored.key());
    RenderRequest.PageNumber page = InstagramSlideRenderSupport.declaresPageNumber(slide.templateKey())
        ? new RenderRequest.PageNumber(slideIndex + 1, slides.size()) : null;
    Map<String, String> brandColors = InstagramSlideRenderSupport.brandColorsFor(post.palette(), bot);
    String photoDataUrl = InstagramSlideRenderSupport.dataUrl(mime, bytes);
    byte[] jpeg = renderer.renderJpeg(new RenderRequest(
        withPhoto.templateKey(), post.palette(), withPhoto.fields(), bot.avatarUrl().orElse(null),
        brandColors, page, photoDataUrl));
    StoredObject renderStored = storage.upload(new StoredObjectRequest(jpeg, "image/jpeg",
        InstagramImageKeys.slideKeySuffix(botId, postId, slideIndex + 1, generation)));
    // customImage stays false: this slide is still the model's template rendering its own brief,
    // not an owner-retouched export — see ReplaceInstagramPostImageUseCase for that distinction.
    Slide next = withPhoto.withImage(renderStored.key(), false);

    List<Slide> nextSlides = new ArrayList<>(slides);
    nextSlides.set(slideIndex, next);
    String oldPhotoKey = slide.photoKey();
    String oldImageKey = slide.imageKey();
    post.replaceSlides(post.palette(), nextSlides);
    InstagramPost saved = posts.save(post);
    // Best-effort, and only after the new state is durable — an already-issued presigned URL must
    // never start resolving to bytes nobody approved, and it can't until these deletes run anyway.
    if (oldPhotoKey != null) {
      storage.delete(oldPhotoKey);
    }
    storage.delete(oldImageKey);
    return saved;
  }

  /** Sniffs the upload's own bytes rather than trusting a client-supplied content type — magic
   *  bytes, not headers, decide what this file actually is. */
  private static String requireJpegOrPng(byte[] bytes) {
    if (bytes != null && bytes.length >= 3
        && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
      return "image/jpeg";
    }
    if (bytes != null && bytes.length >= 4
        && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
      return "image/png";
    }
    throw new IllegalArgumentException(
        "the uploaded photo is not a JPEG or PNG image");
  }

  private static void requireSizeCap(byte[] bytes) {
    if (bytes.length > MAX_PHOTO_BYTES) {
      throw new IllegalArgumentException(
          "the uploaded photo exceeds the " + (MAX_PHOTO_BYTES / (1024 * 1024))
              + " MB limit Instagram allows for a published image");
    }
  }

  /** Reads the image's pixel size from its header — no full decode — and refuses anything whose
   *  short side falls under the artboard's minimum. No EXIF restriction: unlike a retouch, this
   *  photo is re-encoded into the composite by Chromium, so its own orientation never reaches
   *  Instagram directly. */
  private static void requireMinShortSide(byte[] bytes) {
    int width;
    int height;
    // MemoryCacheImageInputStream directly: ImageIO.createImageInputStream would back the
    // already-in-memory bytes with a temp file per upload, and can return null. Catching
    // RuntimeException as well as IOException, because JDK image readers have historically thrown
    // unchecked exceptions on fuzzed headers — a corrupt file is a 400, never a 500.
    try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw new IllegalArgumentException("the uploaded file could not be read as an image");
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(in);
        width = reader.getWidth(0);
        height = reader.getHeight(0);
      } finally {
        reader.dispose();
      }
    } catch (IllegalArgumentException ex) {
      throw ex;
    } catch (IOException | RuntimeException ex) {
      throw new IllegalArgumentException("the uploaded file could not be read as an image", ex);
    }
    int shortSide = Math.min(width, height);
    if (shortSide < MIN_SHORT_SIDE) {
      throw new IllegalArgumentException(
          "the uploaded photo is " + width + "x" + height + " px, but its shorter side must be "
              + "at least " + MIN_SHORT_SIDE + " px");
    }
  }
}
