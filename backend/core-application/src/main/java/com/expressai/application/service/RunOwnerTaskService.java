package com.expressai.application.service;

import com.expressai.application.policy.OwnerActionPolicy;
import com.expressai.application.port.in.OwnerTaskUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerAiGateway.Continuation;
import com.expressai.application.port.out.OwnerAiGateway.Mode;
import com.expressai.application.port.out.OwnerAiGateway.Request;
import com.expressai.application.port.out.OwnerAiGateway.Result;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerAiGateway.ToolOutcome;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.application.service.support.ClaimAnnotator;
import com.expressai.application.service.support.CustomerMemoryTool;
import com.expressai.application.service.support.OwnerAgentToolkit;
import com.expressai.application.service.support.SingleReadGuard;
import com.expressai.application.spend.SpendAttribution;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.id.MessageId;
import com.expressai.domain.id.OwnerTaskId;
import com.expressai.domain.valuetype.CustomerMemory;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Owner background tasks (spec 2026-09-09-owner-background-tasks-design §3): the worker loop
 *  the chat agent delegates to, on its own single-thread executor. Claim-before-run, heartbeat
 *  per round, honest failure, and one report bubble on the OWNER_ADMIN thread — held outside
 *  the 24h window and flushed on the owner's next message.
 *
 *  <p>The worker never writes the row it loaded once. Every mutation goes through
 *  {@link #writeBack}, which re-reads the row and applies the change only while it is still
 *  RUNNING. The chat turn can cancel a task between two rounds, on another thread; a stale save
 *  would write RUNNING back over CANCELLED and resurrect a row the owner already killed (and
 *  with it the one-active-per-thread index). Re-reading is also what stops the loop: when
 *  {@code writeBack} returns null the task is no longer ours, so the round ends with no model
 *  call and no message. */
@Service
public class RunOwnerTaskService implements OwnerTaskUseCase {

  private static final System.Logger log = System.getLogger(RunOwnerTaskService.class.getName());

  static final String TASKS_NAMESPACE = "owner-tasks";
  static final Duration RESUBMIT_AFTER = Duration.ofMinutes(1);
  static final int TICK_LIMIT = 20;
  static final String PROGRESS_TOOL = "note_progress";
  /** Meta rejects a text body over 4 096 characters, and a rejected send releases the delivery
   *  claim — so an over-long report would be retried forever and never reach the owner. 4 000
   *  leaves room under the limit for anything the transport adds. */
  static final int MAX_REPORT_CHARS = 4000;
  static final String CUT_NOTICE_EN =
      "…\n\n[Report cut at the WhatsApp length limit. Ask me for the rest in smaller pieces.]";
  static final String CUT_NOTICE_ES = "…\n\n[Informe cortado en el límite de longitud de "
      + "WhatsApp. Pídeme el resto por partes.]";
  /** The cap on an owner-facing failure reason, sanitised like a memory value: a driver message
   *  can be multi-line and unbounded, and it is read on WhatsApp. */
  static final int MAX_REASON_CHARS = 200;

  private final Executor executor;
  private final OwnerTaskRepository tasks;
  private final OwnerAiGateway ai;
  private final OwnerAgentToolkit toolkit;
  private final ClaimAnnotator claimAnnotator;
  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final OwnerThreadDelivery delivery;
  private final IdGenerator ids;
  private final RateLimitCounter rateLimits;
  private final Clock clock;
  private final int dailyCap;
  private final int maxRounds;
  private final Duration budget;
  private final Duration staleAfter;

  public RunOwnerTaskService(
      @Qualifier("ownerTaskExecutor") Executor executor,
      OwnerTaskRepository tasks, OwnerAiGateway ai, OwnerAgentToolkit toolkit,
      ClaimAnnotator claimAnnotator,
      BotRepository bots, ConversationRepository conversations, OwnerThreadDelivery delivery,
      IdGenerator ids, RateLimitCounter rateLimits, Clock clock,
      @Value("${expressai.owner-tasks.daily-cap:5}") int dailyCap,
      @Value("${expressai.owner-tasks.max-rounds:12}") int maxRounds,
      @Value("${expressai.owner-tasks.budget-seconds:480}") int budgetSeconds,
      @Value("${expressai.owner-tasks.stale-minutes:15}") int staleMinutes) {
    this.executor = Objects.requireNonNull(executor);
    this.tasks = Objects.requireNonNull(tasks);
    this.ai = Objects.requireNonNull(ai);
    this.toolkit = Objects.requireNonNull(toolkit);
    this.claimAnnotator = Objects.requireNonNull(claimAnnotator);
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.delivery = Objects.requireNonNull(delivery);
    this.ids = Objects.requireNonNull(ids);
    this.rateLimits = Objects.requireNonNull(rateLimits);
    this.clock = Objects.requireNonNull(clock);
    this.dailyCap = dailyCap;
    this.maxRounds = maxRounds;
    this.budget = Duration.ofSeconds(budgetSeconds);
    this.staleAfter = Duration.ofMinutes(staleMinutes);
  }

  @Override
  public String start(Bot bot, Conversation ownerThread, String goal, Instant now) {
    Optional<OwnerTask> active = tasks.findActiveByConversation(ownerThread.id());
    if (active.isPresent()) {
      return "Error: a task is already running: «" + OwnerAgentToolkit.oneLine(active.get().goal())
          + "». Cancel it first (cancel_background_task) or wait for its report.";
    }
    OwnerTask task;
    try {
      task = OwnerTask.queue(OwnerTaskId.of(ids.newId()), bot.id(), ownerThread.id(), goal, now);
    } catch (IllegalArgumentException blank) {
      return "Error: the goal is empty. Nothing was queued.";
    }
    if (rateLimits.incrementToday(TASKS_NAMESPACE, bot.id().value()) > dailyCap) {
      return "Error: daily limit of " + dailyCap + " background tasks reached for this bot. "
          + "Nothing was queued; it resets at midnight.";
    }
    tasks.save(task);
    tasks.afterCommit(() -> submit(task.id()));
    return "Task queued: «" + task.goal() + "». You will NOT see its result in this turn; tell "
        + "the owner you will write back on this chat when it is done, and do not answer the "
        + "goal yourself now.";
  }

  @Override
  public String cancel(Conversation ownerThread, Instant now) {
    Optional<OwnerTask> active = tasks.findActiveByConversation(ownerThread.id());
    if (active.isEmpty()) {
      return "Nothing to cancel: no task is queued or running.";
    }
    OwnerTask task = active.get();
    if (!tasks.cancelActive(task.id(), now)) return "Nothing to cancel: the task finished.";
    return "Cancelled: «" + task.goal() + "»";
  }

  /** Hands the task to the executor. A full queue leaves the row QUEUED for the tick. */
  void submit(OwnerTaskId id) {
    try {
      executor.execute(() -> run(id));
    } catch (RejectedExecutionException full) {
      log.log(Level.WARNING, "[owner-task] executor full, " + id.value() + " stays QUEUED");
    }
  }

  /** The unit of work. Package-private for the tests; the executor is the only other caller. */
  void run(OwnerTaskId id) {
    Instant claimedAt = clock.now();
    if (!tasks.claimForRun(id, claimedAt)) {
      return;
    }
    OwnerTask task = tasks.findById(id).orElse(null);
    if (task == null) {
      return;
    }
    Bot bot = bots.findById(task.botId()).orElse(null);
    Conversation thread = conversations.findById(task.conversationId()).orElse(null);
    if (bot == null || thread == null
        || (thread.isManager() && !delivery.lines().bound(bot, thread))) {
      writeBack(id, fresh -> fresh.fail("bot or thread no longer exists", clock.now()));
      return;
    }
    try {
      loop(task, bot, thread, claimedAt);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-task] " + id.value() + " failed", ex);
      writeBack(id, fresh ->
          fresh.fail(reason("unexpected failure: " + ex.getMessage()), clock.now()));
    }
    // Re-read once more: the loop settled the row through writeBack, and the object it settled
    // is the only one that knows whether there is anything to deliver.
    OwnerTask settled = tasks.findById(id).orElse(null);
    if (settled != null && settled.undelivered()) {
      deliver(bot, thread, settled, clock.now());
    }
  }

  private void loop(OwnerTask claimed, Bot bot, Conversation loadedThread, Instant startedAt) {
    try (var spend = SpendAttribution.forBot(bot.id().value())) {
      loopUnscoped(claimed, bot, loadedThread, startedAt);
    }
  }

  private void loopUnscoped(OwnerTask claimed, Bot bot, Conversation loadedThread,
      Instant startedAt) {
    OwnerTaskId id = claimed.id();
    String goal = claimed.goal();
    String botContext = toolkit.buildBotContext(bot, loadedThread, startedAt);
    Continuation continuation = null;
    List<ToolOutcome> outcomes = List.of();
    SingleReadGuard readGuard = new SingleReadGuard();
    for (int round = 0; round <= maxRounds; round++) {
      Instant now = clock.now();
      boolean budgetSpent = Duration.between(startedAt, now).compareTo(budget) >= 0;
      boolean allowTools = round < maxRounds && !budgetSpent;
      // The heartbeat is written BEFORE the model call: it re-reads, so a cancel that landed
      // while the previous round's tools ran stops the task here instead of paying for a round
      // whose answer nobody will read.
      if (writeBack(id, fresh -> fresh.roundDone(now)) == null) {
        return;
      }
      // The thread is re-read every round because the read tools render from it, and because
      // remember_owner_fact mutates the instance they are handed. It is NOT written back unless
      // that tool actually ran: ConversationRepository.save writes every scalar column, so
      // saving an untouched round-old snapshot would silently revert an owner /reset
      // (contextCheckpointAt), a Memory-panel edit or a pause that landed mid-round, and rewind
      // updatedAt on every single round of a twelve-round task.
      Conversation thread = conversations.findById(claimed.conversationId()).orElse(null);
      if (thread == null) {
        writeBack(id, fresh -> fresh.fail("the thread no longer exists", clock.now()));
        return;
      }
      Result result;
      try {
        result = ai.process(new Request(Mode.TASK, botContext, List.<Message>of(), goal,
            continuation, outcomes, allowTools));
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[owner-task] model call failed on round " + round, ex);
        writeBack(id, fresh ->
            fresh.fail("the model call failed (" + reason(ex.getMessage()) + ")", clock.now()));
        return;
      }
      continuation = result.continuation();
      outcomes = List.of();
      if (result.truncated()) {
        writeBack(id, fresh -> fresh.fail("the report ran past the length limit", clock.now()));
        return;
      }
      if ((result.toolCalls().isEmpty() && !result.paused()) || !allowTools) {
        String report = result.reply() == null ? "" : result.reply();
        if (report.isBlank()) {
          // An empty answer is a failed task, not a done one: reporting DONE here would send
          // the owner the failure sentence with reason "unknown" and log a delivered report
          // that says nothing.
          writeBack(id, fresh -> fresh.fail("the model returned an empty report", clock.now()));
          return;
        }
        // Nobody reads this task's intermediate rounds — the report is the owner's only look at
        // what the task found, so a citation it could not confirm needs flagging here same as a
        // chat reply.
        String annotated = claimAnnotator.annotate(bot, report, result.citations());
        writeBack(id, fresh -> fresh.complete(annotated, clock.now()));
        return;
      }
      List<ToolOutcome> settled = new ArrayList<>();
      boolean memoryWritten = false;
      for (ToolCall call : result.toolCalls()) {
        String outcome = readGuard.refuse(call);
        if (outcome == null) {
          outcome = dispatch(id, bot, thread, call, clock.now(),
              budget.minus(Duration.between(startedAt, clock.now())));
          if (outcome != null) {
            readGuard.ran(call, outcome);
          }
        }
        memoryWritten |= CustomerMemoryTool.OWNER_NAME.equals(call.name());
        if (outcome == null) {
          // Cancelled mid-round: still persist a fact an earlier tool of this same round wrote
          // (remember_owner_fact), because the owner asked for it.
          persistOwnerMemory(thread, memoryWritten);
          return;
        }
        settled.add(new ToolOutcome(call.id(), outcome, outcome.startsWith("Error")));
      }
      persistOwnerMemory(thread, memoryWritten);
      outcomes = settled;
    }
    // Unreachable: the last iteration is round == maxRounds, where allowTools is false and the
    // branch above always returns. Nothing after the loop.
  }

  /** Re-reads the row, applies {@code change} only while the task is still RUNNING (a cancel
   *  from the chat turn lands on another thread), saves, and returns the fresh object — or null
   *  when the task is no longer ours to write. */
  private OwnerTask writeBack(OwnerTaskId id, Consumer<OwnerTask> change) {
    OwnerTask fresh = tasks.findById(id).orElse(null);
    if (fresh == null || fresh.status() != OwnerTask.Status.RUNNING) {
      return null;
    }
    change.accept(fresh);
    return tasks.updateRunning(fresh) ? fresh : null;
  }

  /** The ONLY thread write a tool round makes, and only when {@code remember_owner_fact} ran.
   *  The memory is copied onto a freshly read instance rather than saving the round's own copy:
   *  the round's instance is up to one round old, and the repository writes every column, so
   *  saving it would revert whatever the owner or the dashboard changed meanwhile. */
  private void persistOwnerMemory(Conversation roundThread, boolean memoryWritten) {
    if (!memoryWritten) {
      return;
    }
    Conversation fresh = conversations.findById(roundThread.id()).orElse(null);
    if (fresh == null) {
      return;
    }
    if (!fresh.contextCheckpointAt().equals(roundThread.contextCheckpointAt())) return;
    fresh.replaceCustomerMemory(roundThread.customerMemory().orElse(null));
    conversations.saveOwnerPost(fresh);
  }

  /** Owner-facing failure reasons are sanitised like a memory value: one line, printable, 200
   *  code points. A raw driver or HTTP message is neither. */
  private static String reason(String raw) {
    String clean = CustomerMemory.sanitize(raw, MAX_REASON_CHARS);
    return clean == null ? "unknown" : clean;
  }

  /** @return the tool result, or null when the task is no longer RUNNING. */
  private String dispatch(OwnerTaskId id, Bot bot, Conversation thread, ToolCall call,
      Instant now, Duration remaining) {
    if (OwnerActionPolicy.level(call.name()).orElse(null) != OwnerActionPolicy.Level.DIRECT) {
      return "Error: action not available during a task.";
    }
    if (PROGRESS_TOOL.equals(call.name())) {
      Object text = call.args() == null ? null : call.args().get("text");
      OwnerTask fresh = writeBack(id, task ->
          task.noteProgress(text == null ? null : text.toString(), now));
      if (fresh == null) {
        return null;
      }
      return "Noted: " + fresh.progress().orElse("(empty)");
    }
    if (!toolkit.handlesRead(call.name())) return "Error: action not available during a task.";
    return toolkit.dispatchRead(bot, thread, call, now, remaining);
  }

  /** One bubble on the owner thread, free-form, only inside the 24h window; otherwise the row
   *  stays undelivered and {@link #flushHeldReports} sends it on the owner's next message. */
  private void deliver(Bot bot, Conversation thread, OwnerTask task, Instant now) {
    // Re-read: the caller's instance was loaded at claim time, up to the whole task ago, and the
    // service-window check is a function of the newest inbound message. A stale instance can
    // only err one way — it holds a report the owner could have received now — but the flush
    // that would rescue it needs the owner to write again, which is exactly what a held report
    // is waiting on.
    Bot current = bots.findById(task.botId())
        .filter(b -> b.ownerId().equals(bot.ownerId())).orElse(null);
    Conversation live = conversations.findById(thread.id()).orElse(null);
    if (current == null || live == null || !current.id().equals(live.botId())) return;
    delivery.lines().notificationTarget(current, live)
        .filter(target -> delivery.reachable(current, target, now))
        .ifPresent(target -> send(current, target, task, now));
  }

  private boolean send(Bot bot, Conversation thread, OwnerTask task, Instant now) {
    boolean dashboard = OwnerThreadDelivery.isDashboard(thread);
    if (!delivery.lines().bound(bot, thread)) return false;
    // A held manager report can also be flushed by the employee. Revalidate that transfer
    // against the database, including a re-verification of the same phone.
    if (!task.conversationId().equals(thread.id())
        && bots.findById(task.botId()).filter(current -> current.ownerId().equals(bot.ownerId())
            && current.adminPhoneVerifiedAt().equals(bot.adminPhoneVerifiedAt())
            && delivery.lines().bound(current, thread)).isEmpty()) return false;
    String text = task.status() == OwnerTask.Status.DONE
        ? task.report().orElse("")
        : failureText(bot, task, thread.isManager());
    if (text.isBlank()) {
      text = failureText(bot, task, thread.isManager());
    }
    // Clamp BEFORE the claim: Meta rejects a body over its length limit, the failed send
    // releases the claim, and the report would be offered to the next flush forever without the
    // owner ever seeing a character of it. The stored report stays whole; only what goes out is
    // cut, and the cut says so.
    if (!dashboard && !thread.isManager()) {
      text = clampToWhatsappLimit(bot, text);
    }
    // Claim the delivery BEFORE the send. The worker thread (deliver) and the ingest thread
    // (flushHeldReports) both start from delivered_at IS NULL, and the WhatsApp round trip is
    // exactly the window in which the owner writes "¿ya está?" — one conditional UPDATE is what
    // makes only one of them send. A lost claim is not an error: the other thread is sending it.
    if (!tasks.claimForDelivery(task.id(), now)) {
      return false;
    }
    String wamid;
    try {
      wamid = thread.isManager()
          ? delivery.sendChunks(bot, thread, text, tasks.reportOffset(task.id()),
              offset -> tasks.advanceReport(task.id(), offset))
          : delivery.send(bot, thread, text);
    } catch (OwnerThreadDelivery.AcceptedChunkFailure failure) {
      log.log(Level.WARNING, "[owner-task] report send failed for " + task.id().value()
          + " after acceptance", failure);
      return false;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-task] report send failed for " + task.id().value(), ex);
      tasks.releaseDelivery(task.id(), now);
      return false;
    }
    // Send first, persist after: a bubble written before a failing send is a message the owner
    // never got, sitting in the history the agent reads next turn — and re-appended on every
    // flush. Nothing is written unless WhatsApp accepted the text.
    Conversation live = conversations.findById(thread.id()).orElse(thread);
    Message bubble = live.appendAssistantMessage(
        MessageId.of(ids.newId()), text, now, MessageOrigin.PROACTIVE);
    conversations.saveOwnerPost(live);
    if (wamid != null) {
      conversations.attachWabaMessageId(bubble.id(), wamid);
    }
    return true;
  }

  @Override
  public int flushHeldReports(Bot bot, Conversation ownerThread, Instant now) {
    int sent = 0;
    var sources = delivery.lines().notificationSources(bot, ownerThread);
    for (OwnerTask task : sources.stream()
        .flatMap(c -> tasks.findUndeliveredByConversation(c.id()).stream()).toList()) {
      try {
        if (send(bot, ownerThread, task, now)) {
          sent++;
        }
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[owner-task] flush failed for " + task.id().value(), ex);
      }
    }
    return sent;
  }

  @Override
  public Tick resubmitAndSweep(Instant now) {
    int resubmitted = 0;
    for (OwnerTask task : tasks.findQueuedBefore(now.minus(RESUBMIT_AFTER), TICK_LIMIT)) {
      submit(task.id());
      resubmitted++;
    }
    int swept = 0;
    for (OwnerTask stale : tasks.findRunningStaleBefore(now.minus(staleAfter), TICK_LIMIT)) {
      try {
        OwnerTask failed = writeBack(stale.id(), fresh -> fresh.fail("lost after a restart", now));
        if (failed == null) {
          continue; // it finished or was cancelled between the query and this write.
        }
        Bot bot = bots.findById(failed.botId()).orElse(null);
        Conversation thread = conversations.findById(failed.conversationId()).orElse(null);
        if (bot != null && thread != null) {
          deliver(bot, thread, failed, now);
        }
        swept++;
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[owner-task] sweep failed for " + stale.id().value(), ex);
      }
    }
    return new Tick(resubmitted, swept);
  }

  /** Cuts an over-long report to {@link #MAX_REPORT_CHARS} code points, notice included, and
   *  says in the owner's language that the rest is missing. Code points, never chars: a cut in
   *  the middle of a surrogate pair is what Meta rejects next. */
  static String clampToWhatsappLimit(Bot bot, String text) {
    if (text.codePointCount(0, text.length()) <= MAX_REPORT_CHARS) {
      return text;
    }
    String notice = OwnerAgentToolkit.isEnglish(bot) ? CUT_NOTICE_EN : CUT_NOTICE_ES;
    int keep = MAX_REPORT_CHARS - notice.codePointCount(0, notice.length());
    return text.substring(0, text.offsetByCodePoints(0, keep)) + notice;
  }

  private static String failureText(Bot bot, OwnerTask task, boolean manager) {
    String goal = OwnerAgentToolkit.oneLine(task.goal());
    String reason = task.error().orElse("unknown");
    if (OwnerAgentToolkit.isEnglish(bot)) {
      return "I couldn't finish the task «" + goal + "» (" + reason + "). Nothing was sent. "
          + "Ask me again and I'll retry, or break it into smaller pieces.";
    }
    if (manager && "va".equalsIgnoreCase(bot.language())) {
      return "No he pogut acabar la tasca «" + goal + "» (" + reason + "). No s’ha enviat res. "
          + "Torna a demanar-m’ho o divideix-la en parts més menudes.";
    }
    return "No he podido terminar la tarea «" + goal + "» (" + reason + "). No se ha enviado "
        + "nada. Pídemelo otra vez y lo reintento, o divídelo en partes más pequeñas.";
  }
}
