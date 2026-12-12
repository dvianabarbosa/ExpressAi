package com.expressai.application.service;

import com.expressai.application.port.in.RetryInstagramGenerationUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.InstagramPostStatus;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Retries one Instagram Lab generation: the same owner/capability/pair guard every sibling Lab
 *  service applies (see {@code DeleteInstagramPostService}, {@code EditInstagramPostService}),
 *  plus one more that is specific to this verb — the row must be {@code FAILED} with no slides —
 *  followed by the same request-thread/worker hand-off {@link GenerateInstagramPostService} uses.
 *
 *  <p>No quota or daily-cap re-check: a retry creates no new row, so it charges nothing the
 *  original {@code generate} call did not already charge — the row already paid for itself when
 *  it was created, and the owner should not be blocked from finishing a generation that failed
 *  through no fault of their own just because the cap has since filled up. */
@Service
public final class RetryInstagramGenerationService implements RetryInstagramGenerationUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final Clock clock;
  private final InstagramGenerationWorker worker;
  private final Executor executor;

  public RetryInstagramGenerationService(
      BotRepository bots,
      InstagramPostRepository posts,
      Clock clock,
      InstagramGenerationWorker worker,
      @Qualifier("instagramGenerationExecutor") Executor executor) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.worker = Objects.requireNonNull(worker, "worker");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  @Override
  public InstagramPost retry(Command command) {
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
    // A FAILED row that already holds slides failed to PUBLISH, not to generate — retrying
    // generation over it would throw away creative the owner may still want to keep. markRetrying
    // itself only checks status, so this narrower FAILED-with-slides case is refused here, ahead
    // of it, with a message that points at the right button instead.
    if (post.status() == InstagramPostStatus.FAILED && !post.slides().isEmpty()) {
      throw new IllegalStateException(
          "this post already has creative from a previous attempt — use Publish to retry "
              + "publishing, not Retry");
    }

    // Throws IllegalStateException for every status but FAILED. Passing clock.now() refreshes
    // generationStartedAt (the sweeper's own clock — see InstagramPost.markRetrying) so this
    // freshly resubmitted worker gets a full timeout window rather than inheriting createdAt,
    // which is typically already stale by the time a retry happens.
    post.markRetrying(clock.now());
    InstagramPost saved = posts.save(post);
    // Submitted only once the row is durable, and by id rather than by object — see
    // GenerateInstagramPostService for why that ordering matters.
    //
    // The worker hard-codes generation-1 storage keys (InstagramImageKeys.slideKeySuffix /
    // photoKeySuffix called with generation=1), so a retried run rewrites the very same
    // `-s{n}-1` / `-p{n}-1` keys the failed attempt (if it got that far) may have written. This
    // is safe precisely because retry is only ever allowed for a FAILED row with EMPTY slides:
    // those keys were never referenced by any slide, never presigned, and at most are
    // best-effort-delete orphans from the failed attempt — overwriting an orphan is harmless.
    executor.execute(() -> worker.run(postId));
    return saved;
  }
}
