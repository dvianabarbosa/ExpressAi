package com.expressai.application.service;

import com.expressai.application.port.in.RefreshWebsiteKnowledgeUseCase;
import com.expressai.application.port.out.BotChangeLock;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.WebsiteKnowledgeGateway;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Runs website fetches off the request thread. The executor is the claim: there is no
 *  FETCHING state, a row stays PENDING until a run lands READY or FAILED on it, and {@link
 *  #resubmitStale} re-queues anything a restart left behind. The in-flight set dedups only the
 *  QUEUE — a bot already waiting is not queued twice (a double Refresh, or the stale tick racing
 *  a fresh save), while a bot whose run has started may be queued once more: that second run
 *  exits at once if the first resolved the row, and is exactly what picks up a website the owner
 *  changed mid-fetch, which would otherwise wait five minutes for the stale tick. A rejected
 *  submit (bounded queue, {@code AbortPolicy}) is swallowed on purpose: the row stays PENDING and
 *  the next stale tick picks it up — running the fetch inline on the caller would put a
 *  two-minute call on a request thread or on the shared {@code taskScheduler}. Every failure
 *  path writes the row — the owner is watching a status pill, and silence there was the failure
 *  mode the Instagram Lab worker taught us to design out. */
@Service
public class RefreshWebsiteKnowledgeService implements RefreshWebsiteKnowledgeUseCase {

  private static final Logger log = System.getLogger(RefreshWebsiteKnowledgeService.class.getName());
  static final Duration STALE_AFTER = Duration.ofMinutes(5);

  private final BotRepository bots;
  private final WebsiteKnowledgeGateway gateway;
  private final Clock clock;
  private final Executor executor;
  private final BotChangeLock lock;
  private final Set<BotId> queued = ConcurrentHashMap.newKeySet();

  public RefreshWebsiteKnowledgeService(
      BotRepository bots,
      WebsiteKnowledgeGateway gateway,
      Clock clock,
      @Qualifier("websiteKnowledgeExecutor") Executor executor,
      BotChangeLock lock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.gateway = Objects.requireNonNull(gateway, "gateway");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.executor = Objects.requireNonNull(executor, "executor");
    this.lock = Objects.requireNonNull(lock, "lock");
  }

  @Override
  public Bot refresh(UserId requesterId, BotId botId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(requesterId);
    bot.requestWebsiteRefresh(clock.now());
    Bot saved = bots.save(bot);
    submit(botId);
    return saved;
  }

  @Override
  public void submit(BotId botId) {
    if (!queued.add(botId)) {
      return; // already waiting in the queue — a double Refresh and the stale tick both land here
    }
    try {
      executor.execute(() -> {
        queued.remove(botId); // the run owns the row from here; a later submit may queue again
        fetchNow(botId);
      });
    } catch (RejectedExecutionException ex) {
      queued.remove(botId);
      log.log(Level.WARNING, "[website-knowledge] submit rejected for " + botId.value()
          + " (queue full or shutting down); the row stays PENDING for the next tick");
    } catch (RuntimeException ex) {
      queued.remove(botId);
      throw ex;
    }
  }

  @Override
  public int resubmitStale() {
    List<Bot> stale = bots.findWebsiteKnowledgePendingBefore(clock.now().minus(STALE_AFTER));
    for (Bot bot : stale) {
      submit(bot.id());
    }
    return stale.size();
  }

  /** The unit of work. Public so the executor lambda and the tests share one path. */
  public void fetchNow(BotId botId) {
    try (var spend = SpendAttribution.forBot(botId.value())) {
      fetchNowUnscoped(botId);
    }
  }

  private void fetchNowUnscoped(BotId botId) {
    Bot bot = bots.findById(botId).orElse(null);
    if (bot == null || !bot.websiteKnowledge().isPending()) {
      return; // superseded, cleared, or already resolved by another submission
    }
    String website = bot.businessProfile().website();
    try {
      String brief = gateway.fetchBrief(website, bot.language(), bot.name());
      lock.during(botId, () -> {
        // Reload before writing: the owner may have changed the site while we read the old one.
        Bot current = bots.findById(botId).orElse(null);
        if (current == null || !Objects.equals(current.businessProfile().website(), website)
            || !current.websiteKnowledge().isPending()) {
          log.log(Level.INFO, "[website-knowledge] dropping brief for " + botId.value()
              + ": website changed mid-fetch");
          return null;
        }
        current.completeWebsiteFetch(brief, clock.now());
        return bots.save(current);
      });
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[website-knowledge] fetch failed for " + botId.value()
          + " (" + website + "): " + ex.getMessage());
      lock.during(botId, () -> {
        Bot current = bots.findById(botId).orElse(null);
        if (current == null || !Objects.equals(current.businessProfile().website(), website)) {
          return null;
        }
        current.failWebsiteFetch(ex.getMessage(), clock.now());
        return bots.save(current);
      });
    }
  }
}
