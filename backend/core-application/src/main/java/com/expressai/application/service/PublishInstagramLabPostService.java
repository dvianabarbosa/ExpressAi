package com.expressai.application.service;

import com.expressai.application.port.in.PublishInstagramLabPostUseCase;
import com.expressai.application.port.in.PublishInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.ObjectStorageGateway;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Publishes a Lab post now, delegating the actual call to Meta to the pre-existing {@link
 *  PublishInstagramPostUseCase} rather than opening a second path to the Graph API.
 *
 *  <p>{@link #publishClaimed} is deliberately package-private and reused by Task 10's scheduler:
 *  having exactly one place that mints the presigned URL and interprets the result is what stops
 *  the owner's Publish button and the scheduled tick from drifting into two different behaviours
 *  against a live Instagram account. */
@Service
public final class PublishInstagramLabPostService implements PublishInstagramLabPostUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final PublishInstagramPostUseCase publishToInstagram;
  private final ObjectStorageGateway storage;
  private final Clock clock;
  private final int presignedUrlTtlMinutes;

  public PublishInstagramLabPostService(
      BotRepository bots,
      InstagramPostRepository posts,
      PublishInstagramPostUseCase publishToInstagram,
      ObjectStorageGateway storage,
      Clock clock,
      @Value("${expressai.instagram-lab.presigned-url-ttl-minutes:15}") int presignedUrlTtlMinutes) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.publishToInstagram = Objects.requireNonNull(publishToInstagram, "publishToInstagram");
    this.storage = Objects.requireNonNull(storage, "storage");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.presignedUrlTtlMinutes = presignedUrlTtlMinutes;
  }

  @Override
  public InstagramPost publish(Command command) {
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

    if (post.status() == InstagramPostStatus.PUBLISHED
        || post.status() == InstagramPostStatus.PUBLISHING) {
      throw new IllegalStateException(
          "an Instagram post in " + post.status() + " cannot be published again");
    }
    // A GENERATING row, or a FAILED one from a generation that never produced any creative, has
    // no image behind it — there is literally nothing to hand Meta. Refused here, before the
    // claim, so such a row can never enter PUBLISHING and sit there.
    if (post.slides().isEmpty()) {
      throw new IllegalStateException("this post has not finished generating");
    }

    // Atomic claim, unconditionally — a DRAFT is the common case and needs it most. Nothing is
    // written to the row until the whole publish completes, and the call to Meta polls the media
    // container for tens of seconds, so until the claim lands the row still reads DRAFT: a
    // reload, a second tab or a proxy retry in that window would put a second real post on the
    // owner's public feed. The loser of the claim gets the 409 RestExceptionHandler maps
    // IllegalStateException to, which is exactly the right answer.
    if (!posts.claimForPublishing(postId)) {
      throw new IllegalStateException(
          "Instagram post " + postId + " is already being published");
    }

    return publishClaimed(bot, post);
  }

  /** Publishes an already-claimed post. Assumes the caller has already won the claim — it does
   *  not re-check status, so the scheduler and the Publish button share exactly one code path to
   *  Meta.
   *
   *  <p>Mints the presigned URL here, never earlier: a post published (or scheduled) for later
   *  must not carry a URL minted — and possibly expired — long before.
   *
   *  <p>Never rethrows, unconditionally: a failed publish is a state the owner can see and retry,
   *  not a 500 raised out of a background tick or a button click. That guarantee covers the whole
   *  method, not just the call to Meta — {@code presignGet} can throw (an unconfigured presigner,
   *  an AWS/network fault) just as easily as the publish call itself, and a persistence hiccup on
   *  the final save must not turn an otherwise-successful (or already-recorded-as-failed) publish
   *  into an unhandled exception either. */
  InstagramPost publishClaimed(Bot bot, InstagramPost post) {
    try {
      List<String> imageUrls = post.slides().stream()
          .map(slide -> storage.presignGet(slide.imageKey(),
              Duration.ofMinutes(presignedUrlTtlMinutes)))
          .toList();
      String mediaId = publishToInstagram.publish(new PublishInstagramPostUseCase.Command(
          bot.ownerId(), bot.id(), imageUrls, publishedCaption(post)));
      post.markPublished(mediaId, clock.now());
    } catch (RuntimeException ex) {
      post.markFailed(InstagramFailureReason.sanitize(ex.getMessage()));
    }
    try {
      return posts.save(post);
    } catch (RuntimeException ex) {
      // The in-memory post already reflects the outcome above; a failure to persist it must not
      // escape as an exception, so hand back the unsaved-but-accurate state instead.
      return post;
    }
  }

  /** The text actually sent to Meta: the caption with hashtags appended, mirroring {@link
   *  com.expressai.domain.instagram.CreativeBrief#publishedCaption()}. */
  private static String publishedCaption(InstagramPost post) {
    if (post.hashtags().isEmpty()) {
      return post.caption();
    }
    String tags = String.join(" ", post.hashtags());
    return post.caption().isBlank() ? tags : post.caption() + "\n\n" + tags;
  }
}
