package com.expressai.application.service;

import com.expressai.application.service.support.OwnerLines;
import com.expressai.application.port.in.AiTurnRunner;
import com.expressai.application.port.in.RunPendingAiTurnUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.application.whatsapp.BurstTail;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ConversationChannel;
import com.expressai.domain.entity.PendingAiTurn;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Drains the burst queue. One claimed row = one conversation whose window has closed; the turn it
 *  runs covers every message that arrived during that window, because by the time we get here the
 *  burst is simply the tail of the conversation's own history. */
@Service
public class RunPendingAiTurnService implements RunPendingAiTurnUseCase {

  private static final System.Logger log = System.getLogger(RunPendingAiTurnService.class.getName());

  /** Bound on how long a tick waits for its claimed batch. Without this, a future can be left
   *  permanently incomplete if the executor is shut down mid-batch: {@code
   *  ThreadPoolExecutor.CallerRunsPolicy.rejectedExecution} only runs the rejected task inline
   *  when the executor is NOT yet shut down ({@code if (!e.isShutdown()) r.run();}) — once shut
   *  down it silently drops the task instead, so the corresponding {@code CompletableFuture} never
   *  completes and an unbounded {@code join()} would park the scheduler thread forever, stalling
   *  Spring's graceful-shutdown phase. Comfortably above a single AI turn's worst case (LLM call
   *  plus tool loop) so it only trips on the shutdown-drop scenario, not a slow-but-healthy turn.
   *  Owner-admin turns ({@code OwnerAgentService}) run their own bounded multi-call tool loop
   *  (up to 5 LLM calls) and were sized to keep that worst case inside this same bound.
   *
   *  <p><b>Ordering invariant — do not break this:</b>
   *  {@code worst-case turn duration < TICK_JOIN_TIMEOUT <= reclaimAfter}.
   *  {@code claimDue}'s reclaim only guards against a worker that died mid-turn; it cannot cancel
   *  a turn that is still genuinely running, and reclaiming does not bump the row's revision (see
   *  {@code PendingAiTurnRepositoryAdapter.claimDue} — the row is unlocked the instant the claiming
   *  transaction commits, well before the turn itself finishes). If {@code reclaimAfter} is shorter
   *  than the time a turn can legitimately still be in flight when this join times out, the very
   *  next tick claims the same row at the same revision and re-runs the turn on top of the first —
   *  two replies to one customer, the exact bug this feature exists to remove. {@code reclaimAfter}
   *  must therefore be validated against this constant at construction time (see the constructor),
   *  not just configured independently.
   *
   *  <p><b>Second, weaker-looking but tighter bound — the one the defaults are set by:</b>
   *  <pre>(batch / executor pool size) x worst-case turn duration &lt; reclaimAfter</pre>
   *  The constructor's {@code reclaimAfter >= TICK_JOIN_TIMEOUT} check is necessary but NOT
   *  sufficient. A claimed row is stamped {@code claimed_at} at claim time, not at start time, so
   *  a row queued behind a full batch keeps ageing while it waits its turn on the executor. With
   *  a batch of {@code n} and a pool of {@code p}, the last row of a batch starts roughly
   *  {@code (n/p - 1) x turn} after the claim; if that plus its own turn exceeds
   *  {@code reclaimAfter}, the next tick reclaims it AT THE SAME REVISION and runs it a second
   *  time — the duplicate reply, and duplicate tool side effects, this feature exists to remove.
   *  With the shipped values (batch 16, pool 4, worst turn ~120s) that is 16/4 x 120 = 480s,
   *  inside the 600s reclaim. Raising {@code expressai.text.burst-batch} without raising the pool
   *  or the reclaim window breaks this: batch 50 gives 50/4 x 120 = 1500s, well past 600s. */
  private static final Duration TICK_JOIN_TIMEOUT = Duration.ofMinutes(5);

  private final OwnerLines lines;
  private final PendingAiTurnRepository pending;
  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final AiTurnRunner turns;
  private final Clock clock;
  private final Executor executor;
  private final int batch;
  private final Duration reclaimAfter;

  public RunPendingAiTurnService(
      PendingAiTurnRepository pending,
      ConversationRepository conversations,
      BotRepository bots,
      AiTurnRunner turns,
      Clock clock,
      @Qualifier("burstTurnExecutor") Executor executor,
      @Value("${expressai.text.burst-batch:16}") int batch,
      @Value("${expressai.text.burst-reclaim-seconds:600}") long reclaimSeconds, OwnerLines lines) {
    this.lines = lines;
    this.pending = pending;
    this.conversations = conversations;
    this.bots = bots;
    this.turns = turns;
    this.clock = clock;
    this.executor = executor;
    this.batch = batch;
    this.reclaimAfter = Duration.ofSeconds(reclaimSeconds);
    // Fail fast: see TICK_JOIN_TIMEOUT's ordering invariant. Reclaim cannot cancel an in-flight
    // turn, so a reclaim window shorter than the join timeout lets the next tick re-claim (at the
    // same revision — reclaiming does not bump it) and re-run a turn that is still genuinely
    // running, producing a duplicate reply.
    if (this.reclaimAfter.compareTo(TICK_JOIN_TIMEOUT) < 0) {
      throw new IllegalArgumentException(
          "expressai.text.burst-reclaim-seconds (" + reclaimSeconds + "s) must be >= the tick "
              + "join timeout (" + TICK_JOIN_TIMEOUT.toSeconds() + "s) — see TICK_JOIN_TIMEOUT's "
              + "javadoc for why a shorter window can produce a duplicate reply.");
    }
  }

  @Override
  public Result run() {
    Instant now = clock.now();
    List<PendingAiTurn> due = pending.claimDue(now, reclaimAfter, batch);
    if (due.isEmpty()) {
      return new Result(0, 0, 0);
    }
    AtomicInteger answered = new AtomicInteger();
    // Turns run concurrently so one slow conversation cannot hold up the rest of the batch, but
    // the tick still waits for the batch before returning — otherwise the next tick could claim
    // and run on top of work still in flight.
    CompletableFuture<Void> batchDone = CompletableFuture.allOf(
        due.stream()
            .map(turn -> CompletableFuture.runAsync(() -> {
              // Opened on the pool thread: attribution is thread-local.
              try (var spend = SpendAttribution.forBot(turn.botId().value())) {
                if (runOne(turn, now)) {
                  answered.incrementAndGet();
                }
              }
            }, executor))
            .toArray(CompletableFuture[]::new));
    try {
      batchDone.orTimeout(TICK_JOIN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).join();
    } catch (RuntimeException ex) {
      // See TICK_JOIN_TIMEOUT: a turn's future never completing (the shutdown-drop scenario) is
      // the only realistic way to land here. Time out and report what finished rather than block
      // the scheduler thread. A turn still genuinely in flight keeps its row claimed and is NOT
      // safe to re-run yet — claimDue's reclaim backstop only reclaims it once reclaimAfter has
      // elapsed, and the constructor enforces reclaimAfter >= TICK_JOIN_TIMEOUT precisely so that
      // window cannot open while this turn might still be running. The backstop exists for a
      // worker that died mid-turn, not to make it safe to abandon a live one on a timeout.
      log.log(Level.WARNING,
          "[burst] tick did not finish within " + TICK_JOIN_TIMEOUT + " for " + due.size()
              + " claimed turn(s)", ex);
    }
    return new Result(due.size(), answered.get(), due.size() - answered.get());
  }

  /** The router's rule (spec 2026-08-29 §1): admin standing comes from the LIVE
   *  {@code bots.admin_phone}, never from the sticky OWNER_ADMIN flag alone. */
  private boolean isLiveAdminLine(Bot bot, Conversation conversation) {
    if (conversation.isManager()) return lines.manager(bot, conversation).isPresent();
    if (!conversation.isOwnerAdmin() || !bot.hasVerifiedAdminPhone()
        || conversation.jid().isInstagram()) {
      return false;
    }
    String digits = com.expressai.application.service.support.PhoneNumbers.digitsOnly(
        conversation.jid().value());
    return digits != null && digits.equals(bot.adminPhone().orElse(null));
  }

  /** @return true when a reply was produced. Every path completes the row: a failed turn is not
   *  retried, because it may already have sent a reply or run a tool with side effects, and a
   *  blind retry could double-charge or double-book. */
  private boolean runOne(PendingAiTurn turn, Instant now) {
    try {
      Optional<Bot> bot = bots.findById(turn.botId());
      Optional<Conversation> conversation = conversations.findById(turn.conversationId());
      if (bot.isEmpty() || conversation.isEmpty()) {
        log.log(Level.WARNING,
            "[burst] pending turn for unknown bot/conversation " + turn.conversationId().value()
                + " — dropping");
        return false;
      }
      if (conversation.get().isManager() && !isLiveAdminLine(bot.get(), conversation.get())) {
        return false;
      }
      if (conversation.get().isBotPaused() && !isLiveAdminLine(bot.get(), conversation.get())) {
        // An operator took the conversation over inside the window. The bubbles stay for them to
        // read; the bot must not speak over a human who is already handling it. The owner's LIVE
        // admin line is exempt: the "human" there IS the sender, the panel cannot see the thread
        // to unpause it, and a stale customer-era pause would otherwise silence the agent
        // forever (the ingest router also clears such pauses — this is the backstop). An
        // UNLINKED owner thread is not exempt: the kind is sticky (spec 2026-09-05 v2) but the
        // customer persona answers it now and the panel shows it, so its pause is a real pause.
        return false;
      }
      BurstTail.Turn split = BurstTail.split(
          conversation.get().recentMessagesForAiContext(
              IngestIncomingWhatsappMessageService.HISTORY_LIMIT));
      if (split.text() == null) {
        // Something replied inside the window — a deterministic path, or the owner by hand.
        // Answering now would be the very duplicate this queue exists to prevent.
        return false;
      }
      // consumedThrough, not `now`: the reply must sort immediately after the last message this
      // turn actually consumed, so that a message arriving while the LLM call is in flight stays
      // in the tail and gets its own turn instead of being closed out and dropped. `now` was read
      // before the load, so it cannot play that role either — see replyStampFor in
      // IngestIncomingWhatsappMessageService.
      turns.runAiTurn(
          bot.get(), conversation.get(), split.historyForAi(), split.text(), now,
          split.consumedThrough());
      return true;
    } catch (RuntimeException ex) {
      log.log(Level.ERROR,
          "[burst] turn failed for conversation " + turn.conversationId().value(), ex);
      return false;
    } finally {
      // Must never escape: this finally already covers the exception path above, so a failure
      // here must be swallowed too — otherwise a transient DB blip completing this one row would
      // propagate out of runOne and fail the whole tick's Result, indistinguishable from a real
      // worker bug and losing the other turns' counters. The row is simply left claimed; claimDue's
      // reclaimAfter backstop hands it out again on a later tick.
      try {
        pending.completeIfUnchanged(turn.conversationId(), turn.revision());
      } catch (RuntimeException ex) {
        log.log(Level.ERROR,
            "[burst] completeIfUnchanged failed for conversation " + turn.conversationId().value()
                + " revision " + turn.revision(), ex);
      }
    }
  }
}
