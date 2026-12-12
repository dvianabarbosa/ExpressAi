package com.expressai.application.service;

import com.expressai.application.port.in.ScheduleInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import com.expressai.domain.id.UserId;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Schedules or cancels an Instagram Lab post's deferred publish.
 *
 *  <p>The owner picks a wall-clock time in their own timezone; this is the only place that
 *  resolves that {@code LocalDateTime} + zone pair to the {@link Instant} the entity and the
 *  due-post scheduler actually compare against, and the only place a typo'd zone id is caught —
 *  at schedule time, while the owner is watching, rather than at fire time when nobody is.
 *
 *  <p>The past and 60-day horizon guards are not re-implemented here: they live on {@link
 *  InstagramPost#schedule} (and are exercised there); this service only surfaces whatever they
 *  raise. */
@Service
public final class ScheduleInstagramPostService implements ScheduleInstagramPostUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final Clock clock;

  public ScheduleInstagramPostService(
      BotRepository bots, InstagramPostRepository posts, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public InstagramPost schedule(Command command) {
    InstagramPost post = loadOwnedPost(command.requesterId(), command.botId(), command.postId());
    // Same reason as the publish path: a post with no slides has no image to publish when its
    // time comes, so it must not reach the scheduler's work list at all. Checked before the
    // timezone so the owner is told what is actually wrong with the post.
    if (post.slides().isEmpty()) {
      throw new IllegalStateException("this post has not finished generating");
    }

    ZoneId zone;
    try {
      zone = ZoneId.of(command.timezone());
    } catch (DateTimeException e) {
      throw new IllegalArgumentException("unknown timezone '" + command.timezone() + "'", e);
    }
    Instant at = command.localDateTime().atZone(zone).toInstant();
    post.schedule(at, command.timezone(), clock.now());
    return posts.save(post);
  }

  @Override
  public InstagramPost cancel(UserId requesterId, BotId botId, InstagramPostId postId) {
    InstagramPost post = loadOwnedPost(requesterId, botId, postId);
    post.cancelSchedule();
    return posts.save(post);
  }

  private InstagramPost loadOwnedPost(UserId requesterId, BotId botId, InstagramPostId postId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }

    InstagramPost post = posts.findById(postId)
        .orElseThrow(() -> new IllegalArgumentException("Instagram post not found: " + postId));
    // Never trust the {botId, postId} pair handed in from the path.
    if (!post.botId().equals(botId)) {
      throw new IllegalArgumentException(
          "Instagram post " + postId + " does not belong to bot " + botId);
    }
    return post;
  }
}
