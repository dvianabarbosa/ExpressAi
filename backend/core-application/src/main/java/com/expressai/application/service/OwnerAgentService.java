package com.expressai.application.service;

import com.expressai.application.service.support.CustomerMemoryTool;
import com.expressai.application.service.support.ManagerPicker;
import static com.expressai.application.service.support.OwnerAgentToolkit.LOCAL_CLOCK;
import static com.expressai.application.service.support.OwnerAgentToolkit.businessZone;
import static com.expressai.application.service.support.OwnerAgentToolkit.isEnglish;

import com.expressai.application.policy.OwnerActionPolicy;
import com.expressai.application.port.in.ExecuteOwnerActionUseCase;
import com.expressai.application.port.in.OwnerTaskUseCase;
import com.expressai.application.port.in.OwnerTurnRunner;
import com.expressai.application.port.in.SendOwnerEmailUseCase;
import com.expressai.application.policy.CreateEventGuardrail;
import com.expressai.application.policy.GuardrailResult;
import com.expressai.application.port.out.CalendarGateway;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.in.ScheduleReminderUseCase;
import com.expressai.application.port.out.MailReaderGateway;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.application.port.out.OwnerAiGateway;
import com.expressai.application.port.out.OwnerAiGateway.Continuation;
import com.expressai.application.port.out.OwnerAiGateway.Request;
import com.expressai.application.port.out.OwnerAiGateway.Result;
import com.expressai.application.port.out.OwnerAiGateway.ToolCall;
import com.expressai.application.port.out.OwnerAiGateway.ToolOutcome;
import com.expressai.application.port.out.OwnerSentEmailRepository;
import com.expressai.application.service.support.OwnerProposalButtons;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.application.service.support.ClaimAnnotator;
import com.expressai.application.service.support.OwnerAgentToolkit;
import com.expressai.application.service.support.OwnerThreadDelivery;
import com.expressai.application.service.support.SingleReadGuard;
import com.expressai.application.service.support.OwnerThreads;
import com.expressai.application.service.support.ProposalDrafts;
import com.expressai.application.service.support.ManagerProposals;
import com.expressai.application.service.support.InstructionPreview;
import com.expressai.application.service.support.SupervisorLevers;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.id.ConversationId;
import com.expressai.application.service.support.WakeToolDispatcher;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Message;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.entity.OwnerSentEmail;
import com.expressai.domain.entity.PendingOwnerAction;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** One turn of the owner admin agent: bounded tool loop over the owner-scoped use cases, reply
 *  delivered on the acting owner thread. Every dispatch passes the REAL owner
 *  UserId (bot.ownerId(), resolved by the router from the verified phone) so the services'
 *  assertOwnedBy/capability checks keep enforcing authorization — this class adds none of its
 *  own (spec 2026-08-29-owner-admin-agent). */
@Service
public class OwnerAgentService implements OwnerTurnRunner, ExecuteOwnerActionUseCase, WakeToolDispatcher {

  private static final System.Logger log = System.getLogger(OwnerAgentService.class.getName());

  static final String TURNS_NAMESPACE = "owner-admin-turns";
  static final int DAILY_TURN_CEILING = 200;
  // Sized against RunPendingAiTurnService.TICK_JOIN_TIMEOUT's "worst turn ~120s" calibration:
  // 4 rounds is up to 5 sequential LLM calls/turn, ample for the v1 read/config toolset without
  // stretching the burst queue's reclaim invariant.
  static final int MAX_TOOL_ROUNDS = 4;
  /** Wall-clock budget for opening NEW rounds. Web search made a round slow enough to matter:
   *  the burst worker reclaims a row it believes is dead, and a turn outliving that window is
   *  answered twice. application.yml pins the invariant — worst-case turn < TICK_JOIN_TIMEOUT
   *  (300s) <= burst-reclaim (600s) — so this budget plus one round's read timeout (240s on the
   *  admin client) must stay under 300s. Deliberately small: fast tool rounds take seconds and
   *  still get several, while a web-search round spends the whole budget and ends the turn —
   *  which is what a search turn wants anyway, since the model answers in the same response. */
  static final Duration TURN_BUDGET = Duration.ofSeconds(50);

  private final ManagerPicker picker;
  private final OwnerAiGateway ai;
  private final OwnerAgentToolkit toolkit;
  private final ClaimAnnotator claimAnnotator;
  private final OwnerTaskUseCase ownerTasks;
  private final RateLimitCounter rateLimits;
  private final IdGenerator ids;
  private final OwnerProposalButtons proposalButtons;
  private final SendOwnerEmailUseCase ownerEmail;
  private final OwnerActionLogRepository actionLog;
  private final OneShotReminderRepository reminders;
  private final Clock clock;
  private final MailReaderGateway mailReader;
  private final BotEmailSender emailSender;
  private final OwnerSentEmailRepository sentEmails;
  private final IntegrationRepository integrations;
  private final CalendarGateway calendar;
  private final GoogleOAuthClient googleOAuthClient;
  private final CreateEventGuardrail createEventGuardrail;
  private final java.time.ZoneId zone;
  private final SupervisorLevers levers;
  private final DashboardTools dashboard;
  private final ProposalDrafts drafts;
  private final ManagerProposals manager;
  private final InstructionPreview preview;
  private final OwnerThreads ownerThreads;
  private final OwnerThreadDelivery messenger;
  private static final Set<String> OTHERS_WORDS = Set.of("dashboard_read", "read_conversation",
      "list_conversations", "query_activity", "search_email", "read_email", "delegate_read",
      "read_website_knowledge");
  private static final Set<String> PHONE_WRITES = Set.of("set_owner_reminder",
      "start_background_task", "cancel_background_task");
  private com.expressai.application.spend.SpendGuard spendGuard =
      com.expressai.application.spend.SpendGuard.OPEN;

  public OwnerAgentService(
      OwnerAiGateway ai,
      OwnerAgentToolkit toolkit,
      ClaimAnnotator claimAnnotator,
      OwnerTaskUseCase ownerTasks,
      OwnerThreadDelivery messenger,
      RateLimitCounter rateLimits,
      IdGenerator ids,
      OwnerProposalButtons proposalButtons,
      SendOwnerEmailUseCase ownerEmail,
      OwnerActionLogRepository actionLog,
      OneShotReminderRepository reminders,
      Clock clock,
      MailReaderGateway mailReader,
      BotEmailSender emailSender,
      OwnerSentEmailRepository sentEmails,
      IntegrationRepository integrations,
      CalendarGateway calendar,
      GoogleOAuthClient googleOAuthClient,
      CreateEventGuardrail createEventGuardrail,
      java.time.ZoneId zone,
      SupervisorLevers levers,
      ProposalDrafts drafts,
      OwnerThreads ownerThreads,
      ManagerProposals manager,
      InstructionPreview preview, ManagerPicker picker, DashboardTools dashboard) {
    this.dashboard = Objects.requireNonNull(dashboard);
    this.picker = picker;
    this.manager = Objects.requireNonNull(manager);
    this.preview = Objects.requireNonNull(preview);
    this.ai = Objects.requireNonNull(ai);
    this.toolkit = Objects.requireNonNull(toolkit);
    this.claimAnnotator = Objects.requireNonNull(claimAnnotator);
    this.ownerTasks = Objects.requireNonNull(ownerTasks);
    this.messenger = Objects.requireNonNull(messenger);
    this.rateLimits = Objects.requireNonNull(rateLimits);
    this.ids = Objects.requireNonNull(ids);
    this.proposalButtons = Objects.requireNonNull(proposalButtons);
    this.ownerEmail = Objects.requireNonNull(ownerEmail);
    this.actionLog = Objects.requireNonNull(actionLog);
    this.reminders = Objects.requireNonNull(reminders);
    this.clock = Objects.requireNonNull(clock);
    this.mailReader = Objects.requireNonNull(mailReader);
    this.emailSender = Objects.requireNonNull(emailSender);
    this.sentEmails = Objects.requireNonNull(sentEmails);
    this.integrations = Objects.requireNonNull(integrations);
    this.calendar = Objects.requireNonNull(calendar);
    this.googleOAuthClient = Objects.requireNonNull(googleOAuthClient);
    this.createEventGuardrail = Objects.requireNonNull(createEventGuardrail);
    this.zone = Objects.requireNonNull(zone);
    this.levers = Objects.requireNonNull(levers);
    this.drafts = Objects.requireNonNull(drafts);
    this.ownerThreads = Objects.requireNonNull(ownerThreads);
  }

  /** Setter-injected so hand-built tests keep the spend cap off. */
  @Autowired(required = false)
  public void setSpendGuard(com.expressai.application.spend.SpendGuard spendGuard) {
    this.spendGuard =
        spendGuard == null ? com.expressai.application.spend.SpendGuard.OPEN : spendGuard;
  }

  @Override
  public void runOwnerTurn(
      Bot bot, Conversation conversation, List<Message> historyForAi, String text,
      Instant now, Instant consumedThrough) {
    BooleanSupplier live = messenger.lines().authority(bot, conversation, consumedThrough);
    if (!live.getAsBoolean()) return;
    // Safety ceiling, not a product quota: bounds a runaway loop or a stolen phone. Owner turns
    // never touch the customer daily limit or the monthly plan quota (spec §6).
    if (rateLimits.incrementToday(TURNS_NAMESPACE, bot.ownerId().value()) > DAILY_TURN_CEILING) {
      deliver(bot, conversation, limitReply(bot, conversation), consumedThrough);
      return;
    }
    // The monthly AI spend cap (spec 2026-10-06-spend-cap) DOES apply here: the agent is the
    // most expensive path an account has. Said plainly instead of the generic failure reply.
    if (!spendGuard.canSpend(bot.id().value(), AiProvider.ANTHROPIC)) {
      deliver(bot, conversation, spendCapReply(bot, conversation), consumedThrough);
      return;
    }

    Map<String, AssistantProposal> staged = new LinkedHashMap<>();
    try {
      answer(bot, conversation, historyForAi, text, now, consumedThrough, live,
          proposal -> staged.put(proposal.id(), proposal));
    } finally {
      // Even if a later tool, annotation or the reply itself fails, expose every staged action.
      for (var proposal : staged.values()) {
        if (!live.getAsBoolean()) break;
        proposalButtons.show(bot, conversation, List.of(proposal));
      }
    }
  }

  private void answer(Bot bot, Conversation conversation, List<Message> historyForAi, String text,
      Instant now, Instant consumedThrough, BooleanSupplier live, Consumer<AssistantProposal> staged) {
    Instant startedAt = clock.now();
    String botContext = toolkit.buildBotContext(bot, conversation, now)
        + drafts.pendingInstructions(bot, conversation, now)
        + (conversation.isManager() ? "\nsurface: manager WhatsApp. For another assistant, "
            + "use show_assistant_picker. Only the owner can select. Connections require "
            + "the dashboard. Do not prefix replies with the assistant name." : "");
    String examples = null;
    String reply = null;
    // The turn's state lives in the gateway's own continuation, not in anything this service
    // re-renders: see OwnerAiGateway.Continuation for why paraphrasing a round is what made the
    // agent invent contact details.
    Continuation continuation = null;
    List<ToolOutcome> outcomes = List.of();
    SingleReadGuard readGuard = new SingleReadGuard();
    boolean customerData = false;
    boolean dashboardData = false;
    boolean othersWords = false;
    String dashboardFallback = null;
    // The card an offer_connection call asked for this turn; it rides on the stored reply.
    ActionCard[] offeredCard = new ActionCard[1];
    for (int round = 0; round <= MAX_TOOL_ROUNDS; round++) {
      if (round > 0 && Duration.between(startedAt, clock.now()).compareTo(TURN_BUDGET) >= 0) {
        // Out of time for another model call: answer with what this turn already has rather
        // than risk the burst worker reclaiming the row and answering the owner twice.
        log.log(Level.WARNING,
            "[owner-agent] turn budget spent after " + round + " round(s), answering early");
        break;
      }
      boolean allowTools = round < MAX_TOOL_ROUNDS;
      Result result;
      try {
        result = ai.process(
            new Request(OwnerAiGateway.Mode.CHAT, botContext, historyForAi, text, continuation,
                outcomes, allowTools, conversation.isManager()));
      } catch (com.expressai.application.spend.AiSpendRefusedException refused) {
        // The allowance ran out during the turn.
        reply = spendCapReply(bot, conversation);
        break;
      } catch (RuntimeException ex) {
        // A read timeout or transport fault used to propagate out of the turn, and the owner
        // saw nothing at all. On WhatsApp, silence is indistinguishable from a dead bot.
        log.log(Level.WARNING, "[owner-agent] model call failed bot=" + bot.id().value()
            + " cause=" + ex.getClass().getSimpleName());
        reply = failureReply(bot, conversation);
        break;
      }
      continuation = result.continuation();
      outcomes = List.of();
      if (result.truncated()) {
        // The answer is cut off mid-sentence. Handing over half of it as if it were the whole
        // answer is exactly the dishonesty this agent must not commit.
        log.log(Level.WARNING, "[owner-agent] answer hit the output ceiling on round " + round);
        reply = truncatedReply(bot, conversation);
        break;
      }
      if ((result.toolCalls().isEmpty() && !result.paused()) || !allowTools) {
        // The no-tools round is terminal even if the gateway violates the contract and returns
        // tool calls anyway: never dispatch on a round the request declared !allowTools for.
        // A citation on a searched fact is not proof it is true of that source — flag whatever
        // ClaimVerificationGateway could not confirm before the owner reads it as settled.
        reply = claimAnnotator.annotate(bot, result.reply(), result.citations());
        break;
      }
      // A pause carries no calls to answer — the outstanding work is already in the
      // continuation, and the next round resumes it rather than starting over.
      List<ToolOutcome> settled = new ArrayList<>();
      for (ToolCall call : result.toolCalls()) {
        String outcome = readGuard.refuse(call);
        if (dashboardFallback != null) {
          outcome = "Error: full proposal does not fit. Use the dashboard.";
        } else if (call.name() != null && ((customerData && "dashboard_change".equals(call.name()))
            || (dashboardData && !toolkit.handlesRead(call.name())
                && !Set.of("dashboard_read", "dashboard_link", "dashboard_actions").contains(call.name())))) {
          outcome = "Error: customer data cannot initiate changes. Ask for a separate owner request.";
        } else if (othersWords && CustomerMemoryTool.OWNER_NAME.equals(call.name())) {
          // Owner memory rides in every later turn: nobody else's words may get in.
          outcome = "Error: other people's words were read this turn. Ask the owner to say it again.";
        }
        if (outcome == null) {
          boolean trying = "preview_instructions".equals(call.name());
          if (trying && examples != null) {
            outcome = "Error: one preview batch per turn.";
          } else {
            if (!live.getAsBoolean()) return;
            Duration remaining = TURN_BUDGET.minus(Duration.between(startedAt, clock.now()));
            try {
              boolean localWrite = call.name() != null && (SupervisorLevers.TOOLS.contains(call.name())
                  || PHONE_WRITES.contains(call.name()));
              outcome = localWrite
                  ? write(bot, conversation, live, () ->
                      dispatch(bot, conversation, call, now, remaining, offeredCard, staged, live))
                  : dispatch(bot, conversation, call, now, remaining, offeredCard, staged, live);
            } catch (RuntimeException failure) {
              // A participating repository may only surface rollback at commit.
              log.log(Level.WARNING, "[owner-agent] tool " + call.name() + " failed bot="
                  + bot.id().value() + " cause=" + failure.getClass().getSimpleName());
              outcome = "Error: could not complete the action.";
            }
            if (outcome == null) return;
            if (trying && !outcome.startsWith("Error")) examples = outcome;
            readGuard.ran(call, outcome);
            if ("dashboard_change".equals(call.name()) && outcome.startsWith(DashboardTools.OVERFLOW)) {
              dashboardFallback = outcome.substring(DashboardTools.OVERFLOW.length());
            }
            if (!outcome.startsWith("Error")) {
              dashboardData |= "dashboard_read".equals(call.name());
              othersWords |= call.name() != null && OTHERS_WORDS.contains(call.name());
              customerData |= dashboardData || (call.name() != null && toolkit.handlesRead(call.name()));
            }
          }
        }
        settled.add(new ToolOutcome(call.id(), outcome, outcome.startsWith("Error")));
      }
      if (dashboardFallback != null) break;
      outcomes = settled;
    }
    if (dashboardFallback != null) reply = dashboardFallback;
    if (reply == null || reply.isBlank()) {
      reply = examples != null ? examples : emptyReplyFallback(bot, conversation);
    }
    if (!live.getAsBoolean()) return;
    messenger.post(
        bot, conversation, reply, consumedThrough.plusNanos(1000), false, offeredCard[0]);
  }

  private String write(Bot bot, Conversation thread, BooleanSupplier live,
      java.util.function.Supplier<String> change) {
    if (OwnerThreadDelivery.isDashboard(thread)) return change.get();
    return messenger.lines().withBotLock(bot, () -> live.getAsBoolean() ? change.get() : null);
  }

  private String dispatch(Bot bot, Conversation conversation, ToolCall call, Instant now,
      Duration remaining, ActionCard[] offeredCard, Consumer<AssistantProposal> staged, BooleanSupplier live) {
    var level = OwnerActionPolicy.level(call.name());
    if (level.isEmpty() || "propose_automation_change".equals(call.name())) {
      return "Error: action not available in chat. Direct the owner to the dashboard.";
    }
    if (call.name().startsWith("dashboard_")) {
      return dashboard.dispatch(bot, conversation, call, live, staged);
    }
    if (level.get() == OwnerActionPolicy.Level.APPROVAL) {
      return stage(bot, conversation, call, now, staged, live);
    }
    if (toolkit.handlesRead(call.name())) {
      return toolkit.dispatchRead(bot, conversation, call, now, remaining);
    }
    try {
      if (SupervisorLevers.TOOLS.contains(call.name())) {
        return levers.apply(bot, conversation, call, now, null);
      }
      return switch (call.name()) {
        case "read_assistant_instructions" -> manager.read(bot);
        case "preview_instructions" -> preview.run(bot, call.args(), remaining);
        case "set_owner_reminder" -> scheduleOwnerReminder(bot, conversation, call.args(), now);
        case "create_calendar_event" -> createCalendarEvent(bot, conversation, call.args(), live);
        // Pure relays (spec 2026-09-09-owner-background-tasks): the chat turn never runs the
        // work, it hands the goal to the use case and puts its wording back on the round.
        case "start_background_task" ->
            ownerTasks.start(bot, conversation, str(call.args(), "goal"), now);
        case "cancel_background_task" -> ownerTasks.cancel(conversation, now);
        case "show_assistant_picker" -> conversation.isManager()
            && Boolean.TRUE.equals(messenger.lines().withBotLock(bot, live::getAsBoolean))
            && picker.show(bot, conversation)
            ? "List sent. The owner chooses." : "Error: no assistant choice here.";
        case "offer_connection" -> offerConnection(bot, conversation, call.args(), offeredCard);
        case "list_calendar_events" -> listCalendarEvents(bot, call.args());
        default -> "Error: unknown tool " + call.name();
      };
    } catch (RuntimeException ex) {
      if ("read_assistant_instructions".equals(call.name())
          || "preview_instructions".equals(call.name())) {
        log.log(Level.WARNING, "[owner-agent] instructions failed bot=" + bot.id().value()
            + " cause=" + ex.getClass().getSimpleName());
        return "Error: instructions unavailable. Try again.";
      }
      log.log(Level.WARNING, "[owner-agent] tool " + call.name() + " failed", ex);
      return "Error: " + ex.getMessage();
    }
  }

  /** The agent offers, it never connects: the card only hands the owner Meta's or Google's popup,
   *  which needs their own login. The channels: and tools: lines of the context are the only
   *  proof of a connection, so an already-connected target comes back as an error and no card is
   *  posted. */
  private String offerConnection(
      Bot bot, Conversation conversation, Map<String, Object> args, ActionCard[] offeredCard) {
    if (conversation.channel() != com.expressai.domain.enums.ConversationChannel.DASHBOARD) {
      return "Error: connect cards are only drawn in the dashboard chat. Tell the owner to open "
          + "the dashboard at app.expressai.bot to connect an account.";
    }
    String channel = String.valueOf(args.get("target")).trim().toLowerCase(java.util.Locale.ROOT);
    ActionCard card;
    switch (channel) {
      case "whatsapp" -> {
        if (bot.isWhatsappConnected()) {
          return "Error: WhatsApp is already connected for this assistant. Do not offer it.";
        }
        card = ActionCard.CONNECT_WHATSAPP;
      }
      case "instagram" -> {
        if (bot.isInstagramConnected()) {
          return "Error: Instagram is already connected for this assistant. Do not offer it.";
        }
        card = ActionCard.CONNECT_INSTAGRAM;
      }
      case "google" -> {
        if (emailSender.googleToolsFor(bot.id()).complete()) {
          return "Error: Google Calendar is connected and email sending is set up. Do not "
              + "offer it.";
        }
        card = ActionCard.CONNECT_GOOGLE;
      }
      default -> {
        return "Error: only whatsapp, instagram and google can be connected from this chat. "
            + "Website chat and voice calls are set up in the dashboard's settings.";
      }
    }
    offeredCard[0] = card;
    return "A connect card for " + channel + " will be shown under your reply. Tell the owner "
        + "to press Connect on it; do not say it is connected.";
  }

  private static final String NO_READER =
      "Error: no email account with inbox reading is connected for this bot. The owner can add "
          + "one in Settings → Integrations → Email account (IMAP fields).";

  private Optional<Integration.ImapCredentials> readCredentials(Bot bot) {
    return emailSender.imapTransportFor(bot.id()).flatMap(Integration::imapCredentials);
  }

  private static final String NO_CALENDAR =
      "Error: no Google Calendar is connected for this bot. The owner can connect one in "
          + "Settings → Integrations → Google Calendar.";

  private static final String CALENDAR_NOT_CONNECTED_OFFER =
      "Error: Google Calendar is not connected, so you cannot see the calendar yet. Say so and "
          + "call offer_connection with target google to show the Connect Google card.";

  /** A read of the calendar returns at most this many events; one more is requested to know
   *  whether any were left out. */
  private static final int MAX_LISTED_EVENTS = 50;

  private static final java.time.format.DateTimeFormatter EVENT_DAY =
      java.time.format.DateTimeFormatter.ofPattern("EEE yyyy-MM-dd", java.util.Locale.ENGLISH);

  private Integration connectedCalendar(Bot bot) {
    return integrations
        .findByBotIdAndType(bot.id(), com.expressai.domain.enums.IntegrationType.GOOGLE_CALENDAR)
        .filter(i -> i.isEnabled() && i.tokens().isPresent())
        .orElse(null);
  }

  /** Ungated read of the owner's chosen calendar. Times come back in the business zone, each
   *  event with an opaque [ref] that update_calendar_event / cancel_calendar_event take. */
  private String listCalendarEvents(Bot bot, Map<String, Object> args) {
    Integration cal = connectedCalendar(bot);
    if (cal == null) {
      return CALENDAR_NOT_CONNECTED_OFFER;
    }
    String fromArg = str(args, "from");
    if (fromArg == null) {
      return "Error: from (YYYY-MM-DD) is required; to is optional and defaults to from.";
    }
    java.time.LocalDate fromDate;
    java.time.LocalDate toDate;
    try {
      fromDate = java.time.LocalDate.parse(fromArg);
      toDate = str(args, "to") == null ? fromDate : java.time.LocalDate.parse(str(args, "to"));
    } catch (java.time.format.DateTimeParseException ex) {
      return "Error: from and to must be dates as YYYY-MM-DD.";
    }
    if (toDate.isBefore(fromDate)) {
      return "Error: to is before from.";
    }
    if (java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) + 1
        > CalendarGateway.MAX_RANGE_DAYS) {
      return "Error: a calendar read covers at most " + CalendarGateway.MAX_RANGE_DAYS
          + " days. Ask for a shorter range or read it in pieces.";
    }
    java.time.ZoneId zone = businessZone(bot);
    List<CalendarGateway.CalendarEvent> found = calendar.listEvents(
        accessToken(cal), CalendarGateway.calendarIdOf(cal),
        fromDate.atStartOfDay(zone).toInstant(), toDate.plusDays(1).atStartOfDay(zone).toInstant(),
        MAX_LISTED_EVENTS + 1);
    String span = fromDate.equals(toDate) ? fromDate.toString() : fromDate + " to " + toDate;
    if (found.isEmpty()) {
      return "No events on " + span + " (" + zone.getId() + ").";
    }
    boolean more = found.size() > MAX_LISTED_EVENTS;
    StringBuilder out = new StringBuilder("Events on ").append(span).append(" (")
        .append(zone.getId()).append("):\n");
    for (CalendarGateway.CalendarEvent event : found.subList(0, Math.min(found.size(), MAX_LISTED_EVENTS))) {
      out.append('[').append(event.id()).append("] ").append(describeEventTime(event, zone))
          .append(" — ").append(event.title());
      if (!event.attendees().isEmpty()) {
        out.append(" (with ").append(String.join(", ", event.attendees())).append(')');
      }
      out.append('\n');
    }
    if (more) {
      out.append("More events exist in this range beyond the first ").append(MAX_LISTED_EVENTS)
          .append(" — say so and ask for a narrower range to see the rest.\n");
    }
    return out.toString().stripTrailing();
  }

  /** "Mon 2027-03-15 10:00–11:00" in the business zone, or "… all day" for a date-only event. */
  static String describeEventTime(CalendarGateway.CalendarEvent event, java.time.ZoneId zone) {
    if (event.start() == null) {
      return "(no time)";
    }
    try {
      if (event.start().length() <= 10) {
        return java.time.LocalDate.parse(event.start()).format(EVENT_DAY) + " all day";
      }
      java.time.ZonedDateTime start =
          java.time.OffsetDateTime.parse(event.start()).atZoneSameInstant(zone);
      String when = start.format(EVENT_DAY) + " " + start.toLocalTime();
      if (event.end() == null || event.end().length() <= 10) {
        return when;
      }
      java.time.ZonedDateTime end =
          java.time.OffsetDateTime.parse(event.end()).atZoneSameInstant(zone);
      return when + "–" + (end.toLocalDate().equals(start.toLocalDate())
          ? end.toLocalTime().toString() : end.format(EVENT_DAY) + " " + end.toLocalTime());
    } catch (java.time.format.DateTimeParseException ex) {
      return event.start();
    }
  }

  /** Ungated write to the OWNER'S own connected calendar — inward-facing (an unwanted event is
   *  one tap to delete), so no approval. Validated by the same {@link CreateEventGuardrail} as
   *  the customer booking path: format, no past dates, 2-year horizon, 50/day. Times are in the
   *  business zone; a missing end_time defaults to one hour after start. */
  private String createCalendarEvent(Bot bot, Conversation thread, Map<String, Object> args,
      BooleanSupplier live) {
    Integration cal = integrations
        .findByBotIdAndType(bot.id(), com.expressai.domain.enums.IntegrationType.GOOGLE_CALENDAR)
        .filter(i -> i.tokens().isPresent())
        .orElse(null);
    if (cal == null) {
      return NO_CALENDAR;
    }
    String title = str(args, "title");
    String date = str(args, "date");
    String start = str(args, "start_time");
    if (title == null || date == null || start == null) {
      return "Error: title, date (YYYY-MM-DD) and start_time (HH:MM) are required.";
    }
    String end = str(args, "end_time");
    if (end == null) {
      end = defaultEndTime(start);
    }
    GuardrailResult check = createEventGuardrail.validate(bot,
        new CreateEventGuardrail.CreateEventArgs(title, date, start, end));
    if (!check.allowed()) {
      return "Error: " + check.reason();
    }
    java.time.ZoneId eventZone = businessZone(bot);
    String token = accessToken(cal);
    if (!OwnerThreadDelivery.isDashboard(thread)
        && !messenger.lines().withBotLock(bot, live::getAsBoolean)) return null;
    CalendarGateway.CalendarEvent created = calendar.createEvent(
        token, CalendarGateway.calendarIdOf(cal),
        new CalendarGateway.NewEvent(
            title, java.time.LocalDate.parse(date), start, end, eventZone.getId()));
    return "Created calendar event \"" + title + "\" on " + date + " " + start + "–" + end
        + " (" + eventZone.getId() + "), id " + created.id() + ".";
  }

  /** One hour after start, clamped to 23:59 so a late-evening note stays a same-day event. A
   *  malformed start is returned as-is and rejected by the guardrail's format check. */
  private static String defaultEndTime(String start) {
    try {
      java.time.LocalTime t = java.time.LocalTime.parse(start);
      return t.isAfter(java.time.LocalTime.of(22, 59)) ? "23:59" : t.plusHours(1).toString();
    } catch (java.time.format.DateTimeParseException ex) {
      return start;
    }
  }

  /** Same refresh-on-expiry the customer path and the calendar picker use. */
  private String accessToken(Integration integration) {
    return new GoogleAccessTokens(integrations, googleOAuthClient, clock).accessToken(integration);
  }

  /** Resolves the reply target NOW, while the mailbox is in front of us: execution on approval must
   *  be deterministic and IMAP-free. Mutates {@code args} in place with {@code to}, {@code
   *  subject}, {@code in_reply_to} and {@code references}. Returns an error string, or null on
   *  success. */
  private String resolveReplyTarget(Bot bot, Map<String, String> args) {
    Integration.ImapCredentials creds = readCredentials(bot).orElse(null);
    if (creds == null) return NO_READER;
    String ref = args.get("ref");
    if (ref == null || ref.isBlank()) return "Error: ref is required — take it from search_email.";
    MailReaderGateway.MessageBody original;
    try {
      original = mailReader.fetch(creds, ref, 1).orElse(null);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-agent] reply target fetch failed", ex);
      return "Error: could not load the message to reply to — " + ex.getMessage();
    }
    if (original == null || original.header().messageId().isBlank()) {
      return "Error: that message is no longer available — search again for a fresh ref.";
    }
    String from = original.header().from();
    Matcher m = Pattern.compile("<([^>]+)>").matcher(from);
    args.put("to", m.find() ? m.group(1) : from);
    String subject = original.header().subject();
    args.put("subject", subject.regionMatches(true, 0, "Re:", 0, 3) ? subject : "Re: " + subject);
    args.put("in_reply_to", original.header().messageId());
    args.put("references", original.header().messageId());
    return null;
  }

  private static String str(Map<String, Object> args, String key) {
    Object v = args.get(key);
    return v == null || String.valueOf(v).isBlank() ? null : String.valueOf(v);
  }

  /** The owner's own reminder. Routed through {@link ScheduleReminderService}'s shared rule set
   *  — the same one the chat tool and the voice agent use — so the future-only check, the 30-day
   *  cap and the timezone resolution cannot drift for this third caller. Only the customer
   *  reminder-automation gate is waived; see that method for why.
   *
   *  <p>The resolved time is reported back WITH its zone. The bot's reminder timezone defaults to
   *  UTC, so a bot that never set one fires "10:00" two hours early for a Spanish owner; naming
   *  the zone makes that visible when the reminder is set rather than when it goes off. */
  private String scheduleOwnerReminder(
      Bot bot, Conversation conversation, Map<String, Object> args, Instant now) {
    String fireAt = args.get("fire_at") == null ? "" : String.valueOf(args.get("fire_at"));
    String note = args.get("note") == null ? "" : String.valueOf(args.get("note"));
    ScheduleReminderUseCase.Result result = ScheduleReminderService.schedule(
        bot, conversation.id(), fireAt, note, null, now, reminders, ids, false);
    if (result instanceof ScheduleReminderUseCase.Scheduled ok) {
      return "Reminder scheduled for " + LOCAL_CLOCK.withZone(ok.zone()).format(ok.fireAt())
          + " (" + ok.zone() + "). Confirm the time to the owner in that zone. "
          + (OwnerThreadDelivery.isDashboard(conversation) ? ""
              : "More than 24 hours after the owner's last WhatsApp message, delivery needs "
                  + "the approved owner_reminder template or it waits until they next write. ")
          + "Scheduled note — " + note;
    }
    ScheduleReminderUseCase.Rejected no = (ScheduleReminderUseCase.Rejected) result;
    return switch (no.reason()) {
      case MISSING_FIRE_AT -> "Error: no time given.";
      case MISSING_INSTRUCTION -> "Error: no note given — say what to remind them about.";
      case INVALID_FIRE_AT_FORMAT ->
          "Error: fire_at must be local date-time as YYYY-MM-DDTHH:MM, with no zone suffix.";
      case NOT_IN_FUTURE -> "Error: that time has already passed in the bot's timezone ("
          + bot.dailyReminderTimezone().orElse(bot.timezone())
          + "). Ask the owner for a future time.";
      case TOO_FAR_OUT -> "Error: reminders cannot be set more than 30 days ahead.";
      default -> "Error: could not schedule the reminder (" + no.reason() + ").";
    };
  }

  private static final Set<String> WAKE_READS = Set.of("get_bot_overview", "get_bot_metrics",
      "query_activity", "list_automations", "search_email", "read_email", "list_conversations",
      "read_conversation", "delegate_read", "read_website_knowledge");

  @Override
  public String dispatchInWake(Bot bot, Conversation ownerThread, ToolCall call, Instant now,
      Duration remaining, Set<ConversationId> eventConversations) {
    var level = OwnerActionPolicy.level(call.name());
    String refused = "Error: not available during a wake. Propose it or tell the owner.";
    if (level.isEmpty()) return refused;
    try {
      if (level.get() == OwnerActionPolicy.Level.APPROVAL) {
        return switch (call.name()) {
          case "send_email", "reply_email", "propose_knowledge_entry", "propose_automation_change" ->
              stage(bot, dashboardThread(bot, ownerThread), call, now, ignored -> {}, () -> true);
          default -> refused;
        };
      }
      if (SupervisorLevers.TOOLS.contains(call.name())) {
        return levers.apply(bot, ownerThread, call, now,
            Objects.requireNonNull(eventConversations));
      }
      if (WAKE_READS.contains(call.name())) {
        return toolkit.dispatchRead(bot, ownerThread, call, now, remaining);
      }
      return refused;
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[supervisor] tool " + call.name() + " failed", ex);
      return "Error: " + ex.getMessage();
    }
  }

  /** Proactive proposals always belong to the dashboard. */
  private Conversation dashboardThread(Bot bot, Conversation acting) {
    return OwnerThreadDelivery.isDashboard(acting) ? acting : ownerThreads.open(bot);
  }

  private String stage(Bot bot, Conversation conversation, ToolCall call, Instant now,
      Consumer<AssistantProposal> staged, BooleanSupplier live) {
    try {
      return switch (call.name()) {
        case "propose_instructions_edit", "propose_instructions_restore", "propose_settings_change" ->
            write(bot, conversation, live, () -> manager.stage(bot, conversation, call, now, staged));
        case "configure_automation", "propose_automation_change" ->
            write(bot, conversation, live, () -> drafts.automationChange(bot, conversation, call.args(), now, staged));
        case "propose_knowledge_entry" ->
            write(bot, conversation, live, () -> drafts.knowledgeEntry(bot, conversation, call.args(), now, staged));
        default -> stageEmailOrCalendar(bot, conversation, call, now, staged, live);
      };
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-agent] staging failed bot=" + bot.id().value()
          + " cause=" + ex.getClass().getSimpleName());
      return "Error: could not stage the action.";
    }
  }

  private String stageEmailOrCalendar(Bot bot, Conversation conversation, ToolCall call, Instant now,
      Consumer<AssistantProposal> staged, BooleanSupplier live) {
    Map<String, String> args = new LinkedHashMap<>();
    // Only the resolver may supply threading headers, event ids and computed event changes.
    List<String> fields = switch (call.name()) {
      case "send_email" -> List.of("to", "subject", "body");
      case "reply_email" -> List.of("ref", "body");
      case "update_calendar_event" -> List.of("ref", "title", "date", "start_time", "end_time");
      case "cancel_calendar_event" -> List.of("ref");
      default -> throw new IllegalArgumentException("unsupported proposal");
    };
    for (String field : fields) {
      Object value = call.args().get(field);
      if (value != null) args.put(field, String.valueOf(value));
    }
    if (call.name().equals("reply_email")) {
      String resolveError = resolveReplyTarget(bot, args);
      if (resolveError != null) return resolveError;
    }
    if (isCalendarChange(call.name())) {
      // Resolved NOW, with the calendar in front of us: the event id travels with the staged
      // action, so approving later never depends on a ref from this turn.
      String resolveError = resolveCalendarTarget(bot, call.name(), args);
      if (resolveError != null) return resolveError;
    }
    String summary = summarize(bot, call.name(), args);
    return write(bot, conversation, live, () -> drafts.stage(bot, conversation,
        proposalKind(call.name()), new LinkedHashMap<>(args), summary, now, staged));
  }

  private static boolean isCalendarChange(String tool) {
    return tool.equals("update_calendar_event") || tool.equals("cancel_calendar_event");
  }

  private static AssistantProposal.Kind proposalKind(String tool) {
    return switch (tool) {
      case "reply_email" -> AssistantProposal.Kind.REPLY_EMAIL;
      case "update_calendar_event" -> AssistantProposal.Kind.UPDATE_CALENDAR_EVENT;
      case "cancel_calendar_event" -> AssistantProposal.Kind.CANCEL_CALENDAR_EVENT;
      case "send_email" -> AssistantProposal.Kind.SEND_EMAIL;
      default -> throw new IllegalArgumentException("unsupported proposal");
    };
  }

  /** Finds the event a ref names, on the calendar the owner chose, and puts what the summary and
   *  the execution need into {@code args}: {@code event_id}, {@code event_title}, {@code
   *  event_when}, {@code attendees}, {@code time_zone} and, for an update, {@code new_title},
   *  {@code new_start}, {@code new_end}. Returns an error string, or null on success. A ref is
   *  the event's Google id: one that is not on this calendar is refused, so the agent cannot act
   *  on an event it made up. */
  private String resolveCalendarTarget(Bot bot, String tool, Map<String, String> args) {
    Integration cal = connectedCalendar(bot);
    if (cal == null) {
      return CALENDAR_NOT_CONNECTED_OFFER;
    }
    String ref = args.get("ref");
    if (ref == null || ref.isBlank()) {
      return "Error: ref is required — take it from list_calendar_events.";
    }
    java.time.ZoneId zone = businessZone(bot);
    CalendarGateway.CalendarEvent event;
    try {
      event = calendar
          .getEvent(accessToken(cal), CalendarGateway.calendarIdOf(cal), ref.strip()).orElse(null);
    } catch (RuntimeException ex) {
      // Keep provider response bodies out of the log and the model context.
      log.log(Level.WARNING, "[owner-agent] calendar target lookup failed for bot "
          + bot.id().value() + ": " + ex.getClass().getSimpleName());
      return "Error: could not reach the owner's Google Calendar to find that event. Tell the "
          + "owner the change was not staged and that they may need to reconnect Google if this "
          + "keeps happening.";
    }
    if (event == null) {
      return "Error: no event with that ref on the calendar. Read the calendar with "
          + "list_calendar_events and use a ref it returned; never guess an event.";
    }
    args.put("event_id", event.id());
    args.put("event_title", event.title());
    args.put("event_when", describeEventTime(event, zone));
    args.put("attendees", String.join(", ", event.attendees()));
    args.put("time_zone", zone.getId());
    if (tool.equals("cancel_calendar_event")) {
      return null;
    }
    String newTitle = blank(args.get("title"));
    String date = blank(args.get("date"));
    String startTime = blank(args.get("start_time"));
    String endTime = blank(args.get("end_time"));
    boolean moves = date != null || startTime != null || endTime != null;
    if (newTitle == null && !moves) {
      return "Error: nothing to change — give a new title and/or a new date, start_time or "
          + "end_time.";
    }
    if (newTitle != null) {
      args.put("new_title", newTitle);
    }
    if (!moves) {
      return null;
    }
    if (event.start() == null || event.start().length() <= 10) {
      return "Error: an all-day event can only be renamed from here, not moved.";
    }
    try {
      java.time.ZonedDateTime oldStart =
          java.time.OffsetDateTime.parse(event.start()).atZoneSameInstant(zone);
      java.time.ZonedDateTime oldEnd = event.end() == null || event.end().length() <= 10
          ? oldStart.plusHours(1)
          : java.time.OffsetDateTime.parse(event.end()).atZoneSameInstant(zone);
      java.time.LocalDate day =
          date == null ? oldStart.toLocalDate() : java.time.LocalDate.parse(date);
      java.time.LocalDateTime newStart = day.atTime(
          startTime == null ? oldStart.toLocalTime() : java.time.LocalTime.parse(startTime));
      java.time.LocalDateTime newEnd = endTime == null
          ? newStart.plus(java.time.Duration.between(oldStart, oldEnd))
          : day.atTime(java.time.LocalTime.parse(endTime));
      newStart = newStart.truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
      newEnd = newEnd.truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
      if (!newEnd.isAfter(newStart)) {
        return "Error: the event would end before it starts.";
      }
      args.put("new_start", newStart.toString());
      args.put("new_end", newEnd.toString());
      return null;
    } catch (java.time.format.DateTimeParseException ex) {
      return "Error: date must be YYYY-MM-DD and start_time / end_time HH:MM.";
    }
  }

  private static String blank(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static String summarizeCalendarChange(Bot bot, String tool, Map<String, String> args) {
    boolean en = isEnglish(bot);
    boolean cancel = tool.equals("cancel_calendar_event");
    StringBuilder out = new StringBuilder(cancel
        ? (en ? "🗓️ Cancel event: " : "🗓️ Cancelar evento: ")
        : (en ? "🗓️ Change event: " : "🗓️ Cambiar evento: "));
    out.append('«').append(args.get("event_title")).append("» (")
        .append(args.get("event_when")).append(')');
    if (!cancel) {
      if (args.get("new_title") != null) {
        out.append(en ? "\n→ New title: " : "\n→ Nuevo título: ").append(args.get("new_title"));
      }
      if (args.get("new_start") != null) {
        java.time.LocalDateTime start = java.time.LocalDateTime.parse(args.get("new_start"));
        java.time.LocalDateTime end = java.time.LocalDateTime.parse(args.get("new_end"));
        out.append(en ? "\n→ New time: " : "\n→ Nueva hora: ")
            .append(start.format(EVENT_DAY)).append(' ').append(start.toLocalTime()).append('–')
            .append(end.toLocalDate().equals(start.toLocalDate())
                ? end.toLocalTime().toString() : end.format(EVENT_DAY) + " " + end.toLocalTime())
            .append(" (").append(args.get("time_zone")).append(')');
      }
    }
    String attendees = args.getOrDefault("attendees", "");
    out.append('\n');
    if (attendees.isBlank()) {
      out.append(en ? "No attendees to notify." : "Sin asistentes a los que avisar.");
    } else {
      out.append(en ? "Will notify: " : "Se avisará a: ").append(attendees);
    }
    return out.toString();
  }

  private static String summarize(Bot bot, String tool, Map<String, String> args) {
    if (isCalendarChange(tool)) {
      return summarizeCalendarChange(bot, tool, args);
    }
    if (tool.equals("send_email") || tool.equals("reply_email")) {
      String body = args.getOrDefault("body", "");
      String prefix = tool.equals("reply_email")
          ? (isEnglish(bot) ? "↩️ Reply to: " : "↩️ Respuesta a: ")
          : (isEnglish(bot) ? "📧 Email to: " : "📧 Email para: ");
      return prefix + args.get("to")
          + (isEnglish(bot) ? "\nSubject: " : "\nAsunto: ") + args.get("subject")
          + "\n\n" + body;
    }
    return tool + " " + args;
  }

  /** Carries out an approved update or cancellation on the calendar. The event id was resolved at
   *  staging, so nothing here depends on the turn that proposed it. A refusal from Google (the
   *  event is gone, the token was revoked) is a cancellation in the ledger, not an execution. */
  private Outcome runCalendarChange(Bot bot, PendingOwnerAction action) {
    boolean en = isEnglish(bot);
    boolean cancel = action.tool().equals("cancel_calendar_event");
    try {
      Integration cal = connectedCalendar(bot);
      if (cal == null) {
        record(action, OwnerActionRecord.Status.CANCELLED, "calendar not connected", clock.now());
        return new Outcome(false, en
            ? "Could not change the event: Google Calendar is no longer connected."
            : "No he podido cambiar el evento: Google Calendar ya no está conectado.");
      }
      String eventId = action.args().getOrDefault("event_id", "");
      if (cancel) {
        calendar.deleteEvent(accessToken(cal), CalendarGateway.calendarIdOf(cal), eventId);
      } else {
        calendar.updateEvent(accessToken(cal), CalendarGateway.calendarIdOf(cal), eventId,
            new CalendarGateway.EventPatch(
                action.args().get("new_title"), action.args().get("new_start"),
                action.args().get("new_end"), action.args().get("time_zone")));
      }
    } catch (RuntimeException ex) {
      log.log(Level.WARNING,
          "[owner-agent] " + action.tool() + " failed for bot " + bot.id(), ex);
      record(action, OwnerActionRecord.Status.CANCELLED, ex.getMessage(), clock.now());
      return new Outcome(false, (en ? "Could not change the event: " : "No he podido cambiar el evento: ")
          + ex.getMessage());
    }
    record(action, OwnerActionRecord.Status.EXECUTED, null, clock.now());
    String title = action.args().getOrDefault("event_title", "");
    return new Outcome(true, cancel
        ? (en ? "✅ Done — «" + title + "» is cancelled." : "✅ Hecho — «" + title + "» cancelado.")
        : (en ? "✅ Done — «" + title + "» is updated." : "✅ Hecho — «" + title + "» actualizado."));
  }

  @Override
  public Outcome run(Bot bot, PendingOwnerAction action) {
    if (isCalendarChange(action.tool())) {
      return runCalendarChange(bot, action);
    }
    if (action.tool().equals("send_email") || action.tool().equals("reply_email")) {
      SendOwnerEmailUseCase.Result result;
      try {
        // in_reply_to/references are only present for reply_email (resolved at stage time);
        // send_email's args never carry them, so this is a fresh send there.
        result = ownerEmail.send(new SendOwnerEmailUseCase.Command(
            bot.ownerId(), bot.id(),
            action.args().getOrDefault("to", ""),
            action.args().getOrDefault("subject", ""),
            action.args().getOrDefault("body", ""),
            action.args().get("in_reply_to"),
            action.args().get("references")));
      } catch (RuntimeException ex) {
        log.log(Level.WARNING,
            "[owner-agent] " + action.tool() + " failed for bot " + bot.id(), ex);
        record(action, OwnerActionRecord.Status.CANCELLED, ex.getMessage(), clock.now());
        return new Outcome(false,
            (isEnglish(bot) ? "Could not send the email: " : "No he podido enviar el email: ")
                + ex.getMessage());
      }
      if (result.sent()) {
        // Tracked for reply-surfacing only when the transport handed back a Message-ID (SMTP);
        // Gmail sends never get one, and there is nothing to correlate a later reply against.
        if (result.messageId() != null) {
          try {
            sentEmails.save(new OwnerSentEmail(result.messageId(), bot.id(),
                action.conversationId(), action.args().getOrDefault("to", ""),
                action.args().getOrDefault("subject", ""), clock.now()));
          } catch (RuntimeException ex) {
            log.log(Level.WARNING,
                "[owner-agent] could not record sent email for reply tracking", ex);
          }
        }
        record(action, OwnerActionRecord.Status.EXECUTED, result.detail(), clock.now());
        return new Outcome(true, isEnglish(bot)
            ? "✅ Done — email sent to " + action.args().get("to") + "."
            : "✅ Hecho — email enviado a " + action.args().get("to") + ".");
      }
      // Refused by a guardrail or the daily cap: nothing left the building, so it is a
      // cancellation in the ledger, not a send.
      record(action, OwnerActionRecord.Status.CANCELLED, result.detail(), clock.now());
      return new Outcome(false,
          (isEnglish(bot) ? "Could not send the email: " : "No he podido enviar el email: ")
              + result.detail());
    }
    return new Outcome(false, isEnglish(bot)
        ? "That staged action is not supported anymore."
        : "Esa acción pendiente ya no está soportada.");
  }

  /** Writes the ledger entry. Best-effort on purpose: a ledger write that fails must not undo a
   *  send that already happened, nor swallow the owner's cancellation. */
  private void record(
      PendingOwnerAction action, OwnerActionRecord.Status status, String detail, Instant at) {
    try {
      actionLog.append(new OwnerActionRecord(
          ids.newId(), action.conversationId(), action.tool(), action.summary(), status, detail,
          at));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[owner-agent] could not record " + status + " for "
          + action.tool(), ex);
    }
  }

  /** The WhatsApp thread sends the owner to the dashboard; the dashboard thread is already
   *  there. */
  private static String elsewhere(Conversation thread, String suffix) {
    return thread.channel() == com.expressai.domain.enums.ConversationChannel.DASHBOARD
        ? "." : suffix;
  }

  private static String limitReply(Bot bot, Conversation thread) {
    if (thread.isManager() && "va".equalsIgnoreCase(bot.language())) {
      return "Has arribat al límit diari. Es reinicia a mitjanit.";
    }
    if (isEnglish(bot)) {
      return "Daily admin-chat limit reached. It resets at midnight"
          + elsewhere(thread, " — the dashboard at app.expressai.bot keeps working.");
    }
    return "Has llegado al límite diario del chat de administración. Se reinicia a medianoche"
        + elsewhere(thread, " — el panel en app.expressai.bot sigue funcionando.");
  }

  private static String spendCapReply(Bot bot, Conversation thread) {
    if (thread.isManager() && "va".equalsIgnoreCase(bot.language())) {
      return "Has esgotat l’assignació mensual d’IA. Revisa el pla al tauler.";
    }
    if (isEnglish(bot)) {
      return "Your account has used this month's AI allowance, so I'm paused. Customer AI "
          + "replies are paused too; you can still answer them yourself. See your plan at "
          + "app.expressai.bot/dashboard/billing to bring me back, or I'm back when the "
          + "month resets.";
    }
    return "Tu cuenta ha usado la asignación de IA de este mes, así que estoy en pausa. Las "
        + "respuestas con IA a clientes también están en pausa; puedes seguir respondiéndoles "
        + "tú. Mira tu plan en app.expressai.bot/dashboard/billing para que vuelva, o volveré "
        + "cuando se renueve el mes.";
  }

  private static String failureReply(Bot bot, Conversation thread) {
    if (thread.isManager() && "va".equalsIgnoreCase(bot.language())) {
      return "No he rebut la resposta. Torna-ho a provar.";
    }
    if (isEnglish(bot)) {
      return "That one failed on my side — I didn't get an answer back. Try again"
          + elsewhere(thread, ", or use the dashboard at app.expressai.bot.");
    }
    return "Eso ha fallado por mi lado — no me ha llegado respuesta. Inténtalo de nuevo"
        + elsewhere(thread, ", o usa el panel en app.expressai.bot.");
  }

  /** Says the answer was cut off instead of passing the fragment off as complete. */
  private static String truncatedReply(Bot bot, Conversation thread) {
    if (thread.isManager() && "va".equalsIgnoreCase(bot.language())) {
      return "La resposta és massa llarga. Demana-me-la per parts.";
    }
    if (isEnglish(bot)) {
      return "My answer ran past its length limit, so I'm not sending a half-finished one. Ask "
          + "me for it in smaller pieces and I'll get through it.";
    }
    return "Mi respuesta se ha pasado del límite de longitud, y prefiero no mandarte una a "
        + "medias. Pídemelo por partes y lo saco entero.";
  }

  private static String emptyReplyFallback(Bot bot, Conversation thread) {
    if (thread.isManager() && "va".equalsIgnoreCase(bot.language())) {
      return "No he pogut completar l’acció. Torna-ho a provar.";
    }
    if (isEnglish(bot)) {
      return "I couldn't finish that one. Try again"
          + elsewhere(thread, ", or use the dashboard at app.expressai.bot.");
    }
    return "No he podido completar esa acción. Inténtalo de nuevo"
        + elsewhere(thread, ", o usa el panel en app.expressai.bot.");
  }

  /** Reply stamped just after consumedThrough — same reasoning as the customer path's
   *  replyStampFor: a message arriving mid-turn must sort after this reply so its own burst
   *  tail stays open. */
  private void deliver(Bot bot, Conversation conversation, String reply, Instant consumedThrough) {
    messenger.post(bot, conversation, reply, consumedThrough.plusNanos(1000), false);
  }
}
