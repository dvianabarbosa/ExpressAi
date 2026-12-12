package com.expressai.application.service;

import com.expressai.application.port.in.SupervisorUseCase;
import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OwnerAssistantNotifier;
import com.expressai.application.port.out.OwnerThreadMessenger;
import com.expressai.application.port.out.SupervisorRepository;
import com.expressai.application.port.out.SupervisorRepository.State;
import com.expressai.application.port.out.SupervisorRepository.Wake;
import com.expressai.application.port.out.SupervisorRepository.WakeEvent;
import com.expressai.application.port.out.SupervisorRepository.WakeStatus;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.application.service.support.SupervisorText;
import com.expressai.application.spend.SpendGuard;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Wakes, the daily brief and urgent emails (openspec change assistant-supervisor). Every limit
 *  is enforced here, in code: the daily budget, the half-of-the-cap rule and the email spacing.
 *  Single instance only, like the burst worker. */
@Service
public class SupervisorService implements SupervisorUseCase {

  static final Duration COALESCE = Duration.ofMinutes(5);
  static final int DAILY_WAKES = 12;
  static final double SPEND_LIMIT = 0.5;
  static final Duration URGENT_SPACING = Duration.ofMinutes(15);
  static final Duration STALE_AFTER = Duration.ofMinutes(15);
  static final int BRIEF_HOUR = 8;
  /** A handoff is read once it is this old, so a row still being committed is not skipped. */
  static final Duration SETTLE = Duration.ofSeconds(30);
  /** Where a bot's cursors start: enough to see what just happened, never the whole history. */
  static final Duration FIRST_LOOKBACK = Duration.ofMinutes(10);

  private static final Logger log = System.getLogger(SupervisorService.class.getName());
  private static final Set<ActivityKind> DAY_WITH_ACTIVITY = EnumSet.of(
      ActivityKind.CUSTOMER_MESSAGE, ActivityKind.ASSISTANT_REPLY, ActivityKind.OWNER_REPLY,
      ActivityKind.HANDOFF, ActivityKind.VOICE_CALL, ActivityKind.PAID_ORDER);

  private final BotRepository bots;
  private final ConversationRepository conversations;
  private final ActivityRepository activity;
  private final SupervisorRepository supervision;
  private final AssistantProposalRepository proposals;
  private final UserRepository users;
  private final OwnerThreads ownerThreads;
  private final OwnerThreadMessenger messenger;
  private final OwnerAssistantNotifier notifier;
  private final SupervisorTurn turn;
  private final IdGenerator ids;
  private final Clock clock;
  private final Executor executor;
  private final boolean enabled;
  private final String appBaseUrl;
  private SpendGuard spend = SpendGuard.OPEN;

  public SupervisorService(BotRepository bots, ConversationRepository conversations,
      ActivityRepository activity, SupervisorRepository supervision,
      AssistantProposalRepository proposals, UserRepository users, OwnerThreads ownerThreads,
      OwnerThreadMessenger messenger, OwnerAssistantNotifier notifier, SupervisorTurn turn,
      IdGenerator ids, Clock clock,
      @Qualifier("supervisorExecutor") Executor executor,
      @Value("${expressai.supervisor.enabled:false}") boolean enabled,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.bots = Objects.requireNonNull(bots);
    this.conversations = Objects.requireNonNull(conversations);
    this.activity = Objects.requireNonNull(activity);
    this.supervision = Objects.requireNonNull(supervision);
    this.proposals = Objects.requireNonNull(proposals);
    this.users = Objects.requireNonNull(users);
    this.ownerThreads = Objects.requireNonNull(ownerThreads);
    this.messenger = Objects.requireNonNull(messenger);
    this.notifier = Objects.requireNonNull(notifier);
    this.turn = Objects.requireNonNull(turn);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.executor = Objects.requireNonNull(executor);
    this.enabled = enabled;
    this.appBaseUrl = Objects.requireNonNull(appBaseUrl);
  }

  @Autowired(required = false)
  public void setSpendGuard(SpendGuard spend) {
    this.spend = spend == null ? SpendGuard.OPEN : spend;
  }

  @Override
  public void tick() {
    if (!enabled) {
      return;
    }
    Instant now = clock.now();
    for (BotId botId : supervision.botsWithActivitySince(now.minus(Duration.ofHours(48)))) {
      try {
        Bot bot = bots.findById(botId).orElse(null);
        if (bot == null) {
          continue;
        }
        look(bot, now);
        brief(bot, now);
      } catch (RuntimeException ex) {
        log.log(Level.WARNING, "[supervisor] tick failed for bot " + botId.value(), ex);
      }
    }
    for (Wake wake : supervision.findDue(now)) {
      submit(() -> runWake(wake.id()));
    }
    for (Wake stale : supervision.findRunningClaimedBefore(now.minus(STALE_AFTER))) {
      if (supervision.finish(stale.id(), WakeStatus.FAILED, now)) {
        bots.findById(stale.botId()).ifPresent(bot -> reportUnreviewed(bot, stale.events()));
      }
    }
  }

  /** Reads what is new since the cursors: it feeds the next wake and, separately, the urgent
   *  email, which has its own cursors because it is spaced out and needs no model. */
  private void look(Bot bot, Instant now) {
    State state = supervision.findState(bot.id())
        .orElseGet(() -> State.startingAt(bot.id(), now.minus(FIRST_LOOKBACK)));
    Instant settled = now.minus(SETTLE);
    List<ActivityRepository.Unanswered> unanswered = activity.unanswered(bot.id(), now);

    List<WakeEvent> events = new ArrayList<>(
        urgentSince(bot, state.handoffCursor(), state.unansweredCursor(), settled, unanswered));
    activity.events(bot.id(), ActivityKind.PAID_ORDER, state.paymentCursor(), settled)
        .forEach(e -> events.add(new WakeEvent(ActivityKind.PAID_ORDER,
            e.conversationId().value(), e.channel(), e.at())));
    if (!events.isEmpty()) {
      collect(bot, events, now);
    }

    List<WakeEvent> urgent = urgentSince(
        bot, state.urgentHandoffCursor(), state.urgentUnansweredCursor(), settled, unanswered);
    Instant lastEmail = state.lastUrgentEmailAt();
    Instant urgentHandoffs = state.urgentHandoffCursor();
    Instant urgentUnanswered = state.urgentUnansweredCursor();
    boolean spaced = lastEmail == null || !now.isBefore(lastEmail.plus(URGENT_SPACING));
    // While it is too soon, the cursors stay put and the next email carries everything.
    if (!urgent.isEmpty() && (spaced || !bot.supervisorUrgentEmail())) {
      if (bot.supervisorUrgentEmail()) {
        emailUrgent(bot, urgent);
        lastEmail = now;
      }
      urgentHandoffs = settled;
      urgentUnanswered = now;
    }
    supervision.saveState(new State(bot.id(), settled, now, settled,
        urgentHandoffs, urgentUnanswered, lastEmail));
  }

  private List<WakeEvent> urgentSince(Bot bot, Instant handoffCursor, Instant unansweredCursor,
      Instant settled, List<ActivityRepository.Unanswered> unanswered) {
    List<WakeEvent> events = new ArrayList<>();
    activity.events(bot.id(), ActivityKind.HANDOFF, handoffCursor, settled)
        .forEach(e -> events.add(new WakeEvent(ActivityKind.HANDOFF,
            e.conversationId().value(), e.channel(), e.at())));
    for (ActivityRepository.Unanswered u : unanswered) {
      // New when it crossed the ten-minute line after the cursor.
      if (u.since().plus(ActivityRepository.UNANSWERED_AFTER).isAfter(unansweredCursor)) {
        events.add(new WakeEvent(ActivityKind.UNANSWERED_CUSTOMER,
            u.conversationId().value(), u.channel(), u.since()));
      }
    }
    return events;
  }

  private void collect(Bot bot, List<WakeEvent> events, Instant now) {
    Optional<Wake> collecting = supervision.findCollecting(bot.id());
    if (collecting.isPresent()) {
      List<WakeEvent> all = new ArrayList<>(collecting.get().events());
      all.addAll(events);
      supervision.updateEvents(collecting.get().id(), all);
      return;
    }
    supervision.insertWake(new Wake(ids.newId(), bot.id(), WakeStatus.COLLECTING, events,
        today(bot, now), now, now.plus(COALESCE)));
  }

  /** Executor thread. */
  void runWake(String wakeId) {
    Wake wake = supervision.findWake(wakeId).orElse(null);
    if (wake == null || wake.status() != WakeStatus.COLLECTING) {
      return;
    }
    Bot bot = bots.findById(wake.botId()).orElse(null);
    if (bot == null) {
      return;
    }
    Instant now = clock.now();
    String skip = whyNoModel(bot, now);
    if (skip != null) {
      if (supervision.skip(wakeId, skip, now)) {
        log.log(Level.INFO, "[supervisor] wake skipped for bot " + bot.id().value() + ": " + skip);
        reportUnreviewed(bot, wake.events());
      }
      return;
    }
    if (!supervision.claim(wakeId, now, today(bot, now))) {
      return;
    }
    List<WakeEvent> events = supervision.findWake(wakeId).map(Wake::events).orElse(wake.events());
    Conversation thread = ownerThreads.open(bot);
    String goal = "What just happened:\n" + digest(bot, events)
        + "\nProposals already waiting for the owner:\n" + waiting(thread);
    Optional<String> reply = turn.run(bot, thread, goal, conversationsOf(events));
    if (reply.isEmpty()) {
      supervision.finish(wakeId, WakeStatus.FAILED, clock.now());
      reportUnreviewed(bot, events);
      return;
    }
    supervision.finish(wakeId, WakeStatus.DONE, clock.now());
    if (!reply.get().isEmpty()) {
      post(bot, reply.get());
    }
  }

  private void brief(Bot bot, Instant now) {
    ZonedDateTime local = now.atZone(bot.zone());
    LocalDate today = local.toLocalDate();
    if (local.getHour() < BRIEF_HOUR || !supervision.claimBrief(bot.id(), today, now)) {
      return;
    }
    if (!submit(() -> runBrief(bot.id(), today))) {
      supervision.releaseBrief(bot.id(), today);
    }
  }

  /** Executor thread. Counts are always sent; the written part only when the budget allows. */
  void runBrief(BotId botId, LocalDate today) {
    Bot bot = bots.findById(botId).orElse(null);
    if (bot == null) {
      return;
    }
    Instant now = clock.now();
    LocalDate day = today.minusDays(1);
    List<ActivityRepository.Count> counts = activity.counts(bot.id(), bot.zone(), day, day,
        EnumSet.allOf(ActivityKind.class), ActivityRepository.GroupBy.CHANNEL, now);
    if (counts.stream().noneMatch(c -> DAY_WITH_ACTIVITY.contains(c.kind()) && c.count() > 0)) {
      return;
    }
    Conversation thread = ownerThreads.open(bot);
    String brief = SupervisorText.brief(bot, day, counts,
        proposals.findPendingByThread(thread.id()).size());
    if (whyNoModel(bot, now) == null) {
      Instant from = day.atStartOfDay(bot.zone()).toInstant();
      Instant to = today.atStartOfDay(bot.zone()).toInstant();
      List<WakeEvent> events = new ArrayList<>();
      activity.events(bot.id(), ActivityKind.HANDOFF, from, to)
          .forEach(e -> events.add(new WakeEvent(ActivityKind.HANDOFF,
              e.conversationId().value(), e.channel(), e.at())));
      activity.unanswered(bot.id(), now)
          .forEach(u -> events.add(new WakeEvent(ActivityKind.UNANSWERED_CUSTOMER,
              u.conversationId().value(), u.channel(), u.since())));
      // The brief's model call is one of the day's wakes.
      String wakeId = ids.newId();
      supervision.insertWake(new Wake(
          wakeId, bot.id(), WakeStatus.RUNNING, events, today, now, now));
      String goal = "Write the daily brief's closing lines for " + day + ". The owner already "
          + "sees these numbers, do not repeat them:\n" + brief
          + "\n\nConversations that needed a person:\n" + digest(bot, events)
          + "\nUse delegate_read to find questions the assistant could not answer; propose a "
          + "knowledge entry for each real gap. Proposals already waiting:\n" + waiting(thread);
      Optional<String> written = turn.run(bot, thread, goal, conversationsOf(events));
      supervision.finish(
          wakeId, written.isPresent() ? WakeStatus.DONE : WakeStatus.FAILED, clock.now());
      if (written.isPresent() && !written.get().isEmpty()) {
        brief = brief + "\n\n" + written.get();
      }
    }
    post(bot, brief);
    if (bot.supervisorBriefEmail()) {
      email(bot, SupervisorText.briefSubject(bot, day),
          brief + "\n\n" + appBaseUrl + "/dashboard/bots/" + bot.id().value());
    }
  }

  /** Why no proactive model call may run right now, null when one may. */
  private String whyNoModel(Bot bot, Instant now) {
    if (supervision.countRuns(bot.id(), today(bot, now)) >= DAILY_WAKES) {
      return "daily_budget";
    }
    return spend.usedFraction(bot.id().value()) >= SPEND_LIMIT ? "spend_half" : null;
  }

  /** A handoff or a waiting customer must reach the owner thread even when no model looked. */
  private void reportUnreviewed(Bot bot, List<WakeEvent> events) {
    List<WakeEvent> urgent = events.stream()
        .filter(e -> e.kind() != ActivityKind.PAID_ORDER)
        .toList();
    if (!urgent.isEmpty()) {
      post(bot, SupervisorText.urgent(bot, urgent, this::label));
    }
  }

  private void emailUrgent(Bot bot, List<WakeEvent> urgent) {
    StringBuilder body = new StringBuilder(SupervisorText.urgent(bot, urgent, this::label));
    body.append("\n");
    conversationsOf(urgent).forEach(id -> body.append("\n").append(appBaseUrl)
        .append("/dashboard/bots/").append(bot.id().value())
        .append("/conversations?c=").append(id.value()));
    email(bot, SupervisorText.urgentSubject(bot), body.toString());
  }

  /** The assistant's notification address if set, else the account's login. Best effort: a lost
   *  email beats one repeated every minute. */
  private void email(Bot bot, String subject, String body) {
    try {
      Optional<String> to = bot.notificationEmail().map(e -> e.value())
          .or(() -> users.findById(bot.ownerId()).map(u -> u.email().value()));
      to.ifPresent(address -> notifier.send(address, subject, body));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[supervisor] email for bot " + bot.id().value() + " not sent", ex);
    }
  }

  private void post(Bot bot, String text) {
    // Opened fresh: a model turn can take a minute and the thread may have been reset meanwhile.
    messenger.post(bot, ownerThreads.open(bot), text, clock.now(), true);
  }

  private String label(String conversationId) {
    return conversations.findById(ConversationId.of(conversationId))
        .map(SupervisorText::contact)
        .orElse(conversationId);
  }

  private String digest(Bot bot, List<WakeEvent> events) {
    StringBuilder out = new StringBuilder();
    for (WakeEvent event : events) {
      Optional<Conversation> conversation =
          conversations.findById(ConversationId.of(event.conversationId()));
      out.append(SupervisorText.digestLine(bot, event, conversation.orElse(null))).append("\n");
    }
    return out.length() == 0 ? "(none)\n" : out.toString();
  }

  private String waiting(Conversation thread) {
    String list = proposals.findPendingByThread(thread.id()).stream()
        .map(p -> "- " + p.kind().tool() + ": " + p.summary().lines().findFirst().orElse(""))
        .reduce("", (a, b) -> a + b + "\n");
    return list.isEmpty() ? "(none)" : list;
  }

  private static Set<ConversationId> conversationsOf(List<WakeEvent> events) {
    Set<ConversationId> ids = new LinkedHashSet<>();
    events.forEach(e -> ids.add(ConversationId.of(e.conversationId())));
    return ids;
  }

  private static LocalDate today(Bot bot, Instant now) {
    return now.atZone(bot.zone()).toLocalDate();
  }

  private boolean submit(Runnable task) {
    try {
      executor.execute(() -> {
        try {
          task.run();
        } catch (RuntimeException ex) {
          log.log(Level.WARNING, "[supervisor] run failed", ex);
        }
      });
      return true;
    } catch (RejectedExecutionException full) {
      log.log(Level.WARNING, "[supervisor] executor full, trying again next tick");
      return false;
    }
  }
}
