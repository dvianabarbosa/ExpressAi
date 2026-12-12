package com.expressai.application.service;

import com.expressai.application.port.in.InstagramPostPreviewUrlUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Mints a short-lived, authenticated URL so the owner's browser can preview a Lab post's
 *  rendered image without the bucket being publicly readable.
 *
 *  <p>The URL is a bearer credential for the object — anyone holding it can fetch the JPEG until
 *  it expires — so it must never appear in a log line. */
@Service
public final class InstagramPostPreviewUrlService implements InstagramPostPreviewUrlUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final ObjectStorageGateway storage;
  private final int presignedUrlTtlMinutes;

  public InstagramPostPreviewUrlService(
      BotRepository bots,
      InstagramPostRepository posts,
      ObjectStorageGateway storage,
      @Value("${expressai.instagram-lab.presigned-url-ttl-minutes:15}") int presignedUrlTtlMinutes) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.presignedUrlTtlMinutes = presignedUrlTtlMinutes;
  }

  @Override
  public String previewUrl(Command command) {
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

    int slideIndex = command.slideIndex();
    if (slideIndex < 0 || slideIndex >= post.slides().size()) {
      throw new IllegalArgumentException(
          "slide index " + slideIndex + " is out of range for a post with "
              + post.slides().size() + " slides");
    }
    return storage.presignGet(
        post.slides().get(slideIndex).imageKey(), Duration.ofMinutes(presignedUrlTtlMinutes));
  }
}
