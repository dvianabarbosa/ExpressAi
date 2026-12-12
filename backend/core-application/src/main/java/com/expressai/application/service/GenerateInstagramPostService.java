package com.expressai.application.service;

import com.expressai.application.port.in.GenerateInstagramPostUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.InstagramPostRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.InstagramPost;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.exception.CapabilityNotProvisionedException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.InstagramPostId;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Starts one Instagram Lab generation: everything that must be refused while the owner is
 *  watching, a {@code GENERATING} row, and the hand-off to {@link InstagramGenerationWorker}.
 *
 *  <p>Nothing creative happens here. A generation now costs a model call, up to ten Chromium
 *  renders and — for photo templates — an image-model call per illustrated slide; run inline that
 *  is a request the browser (and the proxy in front of it) times out of long before it finishes,
 *  leaving the owner staring at an error while the work completes invisibly. So the request
 *  thread only writes the row the owner immediately sees as "generating" and submits the rest to
 *  a bounded pool.
 *
 *  <p>Every guard stays here, on the request thread, and every one of them runs BEFORE the row
 *  exists: an owner over their quota, past the daily cap, without the capability or without a
 *  connected Instagram account must get a synchronous error they can act on — not a row that
 *  fails asynchronously a minute later. It also keeps the quota honest, since the quota counts
 *  rows.
 *
 *  <p>The row is saved before the submit, never after: the worker loads the post by id, so it
 *  must already be durable when the pool picks the task up. */
@Service
public final class GenerateInstagramPostService implements GenerateInstagramPostUseCase {

  private final BotRepository bots;
  private final InstagramPostRepository posts;
  private final Clock clock;
  private final IdGenerator ids;
  private final UserRepository users;
  private final InstagramLabQuotas quotas;
  private final int dailyGenerationLimit;
  private final InstagramGenerationWorker worker;
  private final Executor executor;
  private com.expressai.application.spend.SpendGuard spendGuard =
      com.expressai.application.spend.SpendGuard.OPEN;

  public GenerateInstagramPostService(
      BotRepository bots,
      InstagramPostRepository posts,
      Clock clock,
      IdGenerator ids,
      UserRepository users,
      InstagramLabQuotas quotas,
      @Value("${expressai.instagram-lab.daily-generation-limit:20}") int dailyGenerationLimit,
      InstagramGenerationWorker worker,
      @Qualifier("instagramGenerationExecutor") Executor executor) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.posts = Objects.requireNonNull(posts, "posts");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.users = Objects.requireNonNull(users, "users");
    this.quotas = Objects.requireNonNull(quotas, "quotas");
    this.dailyGenerationLimit = dailyGenerationLimit;
    this.worker = Objects.requireNonNull(worker, "worker");
    this.executor = Objects.requireNonNull(executor, "executor");
  }

  /** Setter-injected so hand-built tests keep the spend cap off. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  public void setSpendGuard(com.expressai.application.spend.SpendGuard spendGuard) {
    this.spendGuard =
        spendGuard == null ? com.expressai.application.spend.SpendGuard.OPEN : spendGuard;
  }

  @Override
  public InstagramPost generate(Command command) {
    BotId botId = command.botId();
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(command.requesterId());
    if (!bot.hasCapability(Bot.CAPABILITY_INSTAGRAM_LAB)) {
      throw new CapabilityNotProvisionedException(botId, Bot.CAPABILITY_INSTAGRAM_LAB);
    }
    bot.instagramUserId()
        .orElseThrow(() -> new IllegalStateException(
            "bot " + botId + " has no instagram account connected"));

    Instant now = clock.now();

    // Before any row: a generation the account's AI budget can't pay for must not leave a
    // GENERATING row to fail ten minutes later (spec 2026-10-06-spend-cap).
    if (!spendGuard.canSpend(botId.value(), AiProvider.ANTHROPIC)) {
      throw new com.expressai.application.spend.SpendCapReachedException(botId.value());
    }
    // AI designs are painted by the image model: no Gemini allowance or key, no AI design.
    // Template designs go on with the Anthropic key alone.
    if (command.designMode() == com.expressai.domain.enums.DesignMode.AI
        && !spendGuard.canSpend(botId.value(), AiProvider.GEMINI)) {
      throw new com.expressai.application.spend.SpendCapReachedException(
          botId.value(), AiProvider.GEMINI);
    }

    // The monthly quota is per plan, per owner — shared across every bot the account owns —
    // and is checked before the daily cap or any row is written so an account at its ceiling
    // never spends a paid generation it can't keep either.
    AccountPlan plan = users.findById(bot.ownerId()).map(User::plan).orElse(AccountPlan.FREE);
    if (!quotas.unlimited(plan)) {
      int quota = quotas.monthlyQuota(plan);
      int used = posts.countCreatedByOwnerSince(
          bot.ownerId(), InstagramLabQuotas.monthStartUtc(now));
      if (used >= quota) {
        throw new IllegalStateException(
            "the " + plan + " plan allows " + quota + " Instagram Lab generations per month; "
                + "the quota resets on the 1st (UTC)");
      }
    }

    // The cap is checked — and refused — before any row exists, so a bot at its limit never
    // spends a paid generation call it can't keep.
    int createdToday = posts.countCreatedSince(botId, now.minus(Duration.ofHours(24)));
    if (createdToday >= dailyGenerationLimit) {
      throw new IllegalStateException(
          "bot " + botId + " has reached its daily Instagram Lab generation limit of "
              + dailyGenerationLimit);
    }

    InstagramPostId postId = InstagramPostId.of(ids.newId());
    InstagramPost post = posts.save(InstagramPost.generating(
        postId, botId, command.ownerNote(), command.designNote(), command.carousel(),
        command.designMode(), now));
    // Submitted only once the row is durable, and by id rather than by object: the worker owns
    // the whole lifecycle of that row from here, and re-reads it on the pool's own thread.
    //
    // That re-read is why the ordering matters. Nothing on this path is transactional, so the
    // repository's own @Transactional save has already committed by the time it returns and the
    // worker's thread can see the row. Wrapping this method in a transaction later would break
    // that: the worker would run — and find nothing — before the commit. If that day comes, the
    // submit has to move to an after-commit callback, not just further down this method.
    executor.execute(() -> worker.run(postId));
    return post;
  }
}
