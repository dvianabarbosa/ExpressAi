package com.expressai.application.service;

import com.expressai.application.port.in.ReplaceInstagramPostImageUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObject;
import com.expressai.application.port.out.ObjectStorageGateway.StoredObjectRequest;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.instagram.InstagramTemplates;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Objects;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Service;

/** Swaps a Lab post's image for an owner-uploaded JPEG (a retouched export of the render).
 *
 *  <p>Instagram's Content Publishing API only accepts JPEG, so anything else is refused here —
 *  at upload time, where the owner can react — rather than surfacing later as a failed publish.
 *  The upload always lands on a brand-new object key, same as a re-render: a presigned URL
 *  already handed out (or queued for the scheduler) must never start resolving to different
 *  bytes; the superseded key is deleted only after the new state is durable. */
@Service
public final class ReplaceInstagramPostImageService implements ReplaceInstagramPostImageUseCase {

  /** Meta's documented ceiling for a published image. */
  static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final ObjectStorageGateway storage;

  public ReplaceInstagramPostImageService(
      BotRepository bots, InstagramPostRepository posts, ObjectStorageGateway storage) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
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
    // Checked before validating or uploading: a doomed replace must not spend an S3 upload
    // before the entity itself refuses the mutation.
    if (!post.isEditable()) {
      throw new IllegalStateException(
          "an Instagram post in " + post.status() + " can no longer be edited");
    }

    byte[] bytes = command.bytes();
    requireJpeg(bytes);

    int slideIndex = command.slideIndex();
    if (slideIndex < 0 || slideIndex >= post.slides().size()) {
      throw new IllegalArgumentException(
          "slide index " + slideIndex + " is out of range for a post with "
              + post.slides().size() + " slides");
    }
    String oldKey = post.slides().get(slideIndex).imageKey();
    int generation = InstagramImageKeys.nextGeneration(
        post.slides().stream().map(InstagramPost.Slide::imageKey).toList());
    StoredObject stored = storage.upload(new StoredObjectRequest(bytes, "image/jpeg",
        InstagramImageKeys.slideKeySuffix(botId, postId, slideIndex + 1, generation)));

    post.replaceImage(slideIndex, stored.key());
    InstagramPost saved = posts.save(post);
    // Best-effort, and only after the new key is durably referenced by the saved row — an
    // already-issued presigned URL for oldKey must never start resolving to bytes the owner
    // never approved, and it can't until this delete runs anyway.
    storage.delete(oldKey);
    return saved;
  }

  private static void requireJpeg(byte[] bytes) {
    if (bytes == null || bytes.length < 3
        || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8 || (bytes[2] & 0xFF) != 0xFF) {
      throw new IllegalArgumentException(
          "the uploaded image is not a JPEG — Instagram only accepts JPEG images");
    }
    if (bytes.length > MAX_IMAGE_BYTES) {
      throw new IllegalArgumentException(
          "the uploaded image exceeds the " + (MAX_IMAGE_BYTES / (1024 * 1024))
              + " MB limit Instagram allows for a published image");
    }
    requireArtboardSize(bytes);
  }

  /** Reads the JPEG's pixel size from its header — no full decode — and refuses anything that
   *  is not exactly the artboard's own {@code 1080x1350}: the templates are designed for the
   *  profile grid at that size, and a retouch must not change the framing. Runs after the size
   *  cap so a too-large payload is never handed to a decoder. */
  private static void requireArtboardSize(byte[] bytes) {
    int width;
    int height;
    // MemoryCacheImageInputStream directly: ImageIO.createImageInputStream would back the
    // already-in-memory bytes with a temp file per upload, and can return null. Catching
    // RuntimeException as well as IOException, because the JDK JPEG reader has historically
    // thrown unchecked exceptions on fuzzed headers — a corrupt file is a 400, never a 500.
    try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw new IllegalArgumentException(
            "the uploaded file could not be read as a JPEG image");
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
      throw new IllegalArgumentException(
          "the uploaded file could not be read as a JPEG image", ex);
    }
    if (width != InstagramTemplates.RENDER_WIDTH || height != InstagramTemplates.RENDER_HEIGHT) {
      throw new IllegalArgumentException(
          "the uploaded image is " + width + "x" + height + " px, but it must be exactly "
              + InstagramTemplates.RENDER_WIDTH + "x" + InstagramTemplates.RENDER_HEIGHT
              + " px — the size of the downloaded image — so the grid framing stays intact");
    }
    if (JpegExifOrientation.of(bytes).orElse(1) != 1) {
      throw new IllegalArgumentException(
          "the uploaded image carries an EXIF orientation that would rotate or flip it when "
              + "published — export it upright, without a rotation tag");
    }
  }
}
