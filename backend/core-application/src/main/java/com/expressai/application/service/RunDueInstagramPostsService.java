package com.expressai.application.service;

import com.expressai.application.port.in.RunDueInstagramPostsUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.enums.InstagramPostStatus;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Fires every Instagram Lab post whose scheduled time has arrived, one cron tick at a time.
 *
 *  <p>A due post is claimed with a single conditional update ({@link
 *  InstagramPostRepository#claimForPublishing}) before anything else touches it, so a post
 *  another tick (or the owner's own Publish button) already won is skipped entirely rather than
 *  published twice. The actual call to Meta — and the presigned URL it needs, minted here rather
 *  than at schedule time so it cannot have expired by the time the post fires — is delegated to
 *  {@link PublishInstagramLabPostService#publishClaimed}, the same code path the Publish button
 *  uses, so the two can never drift into different behaviour against a live Instagram account.
 *
 *  <p>A due post whose bot has since disconnected Instagram is marked {@code FAILED} immediately
 *  rather than retried: {@link InstagramPostRepository#findDueScheduled} only returns {@code
 *  SCHEDULED} rows, so once this one is {@code FAILED} it never comes back on its own. (Token
 *  <em>expiry</em> is handled separately by {@code InstagramTokenRefreshScheduler}; this covers
 *  <em>disconnection</em>, which that scheduler does not.)
 *
 *  <p>Best-effort per post: one post that blows up (a repository hiccup, an unexpected runtime
 *  exception outside the paths {@code publishClaimed} already guards) must not abandon the rest
 *  of the batch, so the loop body runs inside its own try/catch.
 *
 *  <p>The same tick also sweeps {@code GENERATING} rows stuck past {@link
 *  #generationTimeoutMinutes} — a generation whose model call (or the render that followed it)
 *  never came back to complete or fail the row, most likely because the process crashed
 *  mid-generation. Each is failed out with a fixed reason so it stops looking live and the owner
 *  can retry it (see {@code RetryInstagramGenerationService}). This runs after the due-post loop,
 *  on the same one-minute tick, rather than as its own scheduler, so there is one fewer cron
 *  entry to keep in sync and the two concerns still can't interfere: the sweep only ever touches
 *  rows the due-post loop above never reads ({@code findDueScheduled} returns only {@code
 *  SCHEDULED} rows). */
@Service
public final class RunDueInstagramPostsService implements RunDueInstagramPostsUseCase {

  private static final Logger log =
      System.getLogger(RunDueInstagramPostsService.class.getName());

  /** Reason recorded on a row the sweeper fails out — a fixed string rather than anything more
   *  specific because the sweeper has no more information than "this row never came back". */
  static final String TIMEOUT_REASON = "generation timed out";

  /** Cap on one sweep, independent of {@link #batchSize}: stuck rows should be rare, and a
   *  much smaller cap keeps one tick's sweep cheap even if a lot of them pile up at once. */
  private static final int STUCK_ROW_SWEEP_LIMIT = 20;

  private final InstagramPostRepository posts;
  private final BotRepository bots;
  private final PublishInstagramLabPostService publishService;
  private final Clock clock;
  private final int batchSize;
  private final int generationTimeoutMinutes;

  public RunDueInstagramPostsService(
      InstagramPostRepository posts,
      BotRepository bots,
      PublishInstagramLabPostService publishService,
      Clock clock,
      @Value("${expressai.instagram-lab.due-post-batch-size:25}") int batchSize,
      @Value("${expressai.instagram-lab.generation-timeout-minutes:10}")
          int generationTimeoutMinutes) {
    this.posts = Objects.requireNonNull(posts, "posts");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.publishService = Objects.requireNonNull(publishService, "publishService");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.batchSize = batchSize;
    this.generationTimeoutMinutes = generationTimeoutMinutes;
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<InstagramPost> due = posts.findDueScheduled(now, batchSize);
    int published = 0;
    int failed = 0;
    for (InstagramPost post : due) {
      try {
        if (!posts.claimForPublishing(post.id())) {
          continue; // another tick (or a concurrent Publish click) already claimed this post
        }
        post.markPublishing();
        Bot bot = bots.findById(post.botId()).orElse(null);
        if (bot == null || bot.instagramAccessToken().isEmpty()) {
          post.markFailed("the Instagram account is no longer connected to this bot");
          posts.save(post);
          failed++;
          continue;
        }
        InstagramPost result = publishService.publishClaimed(bot, post);
        if (result.status() == InstagramPostStatus.PUBLISHED) {
          published++;
        } else {
          failed++;
        }
      } catch (RuntimeException ex) {
        // One bad post must not abandon the rest of the batch.
        log.log(Level.ERROR, "instagram-lab: publishing " + post.id().value() + " failed", ex);
        post.markFailed(InstagramFailureReason.sanitize(ex.getMessage()));
        posts.save(post);
        failed++;
      }
    }

    int timedOut = sweepStuckGenerating(now);
    return new Result(due.size(), published, failed, timedOut);
  }

  /** Fails out every {@code GENERATING} row started more than {@link #generationTimeoutMinutes}
   *  before {@code now}. Best-effort per row, same as the due-post loop above: one row that
   *  cannot be saved must not stop the rest of the sweep. */
  private int sweepStuckGenerating(Instant now) {
    List<InstagramPost> stuck = posts.findStuckGenerating(
        now.minus(Duration.ofMinutes(generationTimeoutMinutes)), STUCK_ROW_SWEEP_LIMIT);
    int timedOut = 0;
    for (InstagramPost post : stuck) {
      try {
        post.markGenerationFailed(TIMEOUT_REASON);
        posts.save(post);
        timedOut++;
      } catch (RuntimeException ex) {
        log.log(Level.ERROR,
            "instagram-lab: sweeping stuck generation " + post.id().value() + " failed", ex);
      }
    }
    return timedOut;
  }
}
