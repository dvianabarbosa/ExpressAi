package com.expressai.application.service;

import com.expressai.application.port.in.ScheduleReminderUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.exception.ConversationNotFoundException;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Backs both entry points that can promise a customer a reminder: the voice agent's
 *  {@code POST /api/internal/voice/reminders} (via {@link #schedule(Command)}, which owns its own
 *  repository fetch since the controller holds no in-memory {@link Bot}/{@link Conversation}) and
 *  the {@code set_oneshot_reminder} chat tool, dispatched from
 *  {@link IngestIncomingWhatsappMessageService}, which already holds the {@code Bot} and {@code
 *  Conversation} it's mid-turn with — routing that path through {@link #schedule(Command)} too
 *  would fetch a redundant, independent copy of both for no benefit (a reminder never mutates the
 *  conversation, so there is no staleness risk to guard against the way {@code
 *  RequestHumanHandoffService} has to). {@link #schedule(Bot, ConversationId, String, String,
 *  String, Instant, OneShotReminderRepository, IdGenerator)} is the one place the actual rule set
 *  lives, so neither caller can drift from the other — see that method for the rules themselves
 *  (reminders-enabled gate, local-time parsing, the bot's reminder timezone, menu-dish date
 *  resolution, the future-only and 30-day-cap checks). */
@Service
public final class ScheduleReminderService implements ScheduleReminderUseCase {

  /** How far ahead a reminder may be scheduled. Enforced here, not by the agent (chat or voice):
   *  keeps stale reminders from accumulating and makes an accidental far-future pick (the model
   *  resolving "2027" instead of "next week") visible as a refusal instead of a silent success. */
  static final long MAX_DAYS_OUT = 30L;

  private final ConversationRepository conversations;
  private final BotRepository bots;
  private final OneShotReminderRepository reminders;
  private final IdGenerator ids;
  private final Clock clock;

  public ScheduleReminderService(
      ConversationRepository conversations,
      BotRepository bots,
      OneShotReminderRepository reminders,
      IdGenerator ids,
      Clock clock) {
    this.conversations = Objects.requireNonNull(conversations, "conversations");
    this.bots = Objects.requireNonNull(bots, "bots");
    this.reminders = Objects.requireNonNull(reminders, "reminders");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result schedule(Command command) {
    // conversationId crosses a process boundary (the voice agent's own prior /session call) and is
    // not trusted input — ConversationId.of fails fast on blank, and an unknown id must fail
    // loudly too: a silently dropped reminder is a customer told "we'll remind you" who never is.
    ConversationId id = ConversationId.of(command.conversationId());
    Conversation conversation = conversations.findById(id)
        .orElseThrow(() -> new ConversationNotFoundException(id));
    Bot bot = bots.findById(conversation.botId())
        .orElseThrow(() -> new IllegalStateException("bot missing for conversation"));
    // An owner who calls their own assistant is asking for themselves, not as a customer.
    boolean ownerCalling = conversation.isOwnerAdmin()
        && IngestIncomingWhatsappMessageService.isLiveAdminLine(bot, conversation.jid());
    return schedule(
        bot, conversation.id(), command.fireAtIso(), command.instruction(), command.menuDish(),
        clock.now(), reminders, ids, !ownerCalling);
  }

  /** The shared rule set both callers run through — package-private and static, taking its
   *  collaborators as parameters rather than reading {@code this.*}, exactly the shape {@code
   *  RequestHumanHandoffService#applyHandoff} already uses for the same reason: {@code
   *  IngestIncomingWhatsappMessageService} already holds the {@code Bot} it's dispatching a tool
   *  call against, so this never re-fetches it.
   *
   *  <p>Deliberately does NOT check {@code bot.onVacationAt(now)}: "tell me when you reopen" is the
   *  scenario this feature exists for, so vacation must never block a reminder the way it blocks an
   *  order or a pledge. */
  static Result schedule(
      Bot bot,
      ConversationId conversationId,
      String fireAtIso,
      String instruction,
      String menuDish,
      Instant now,
      OneShotReminderRepository reminders,
      IdGenerator ids) {
    return schedule(bot, conversationId, fireAtIso, instruction, menuDish, now, reminders, ids,
        true);
  }

  /** @param requireRemindersEnabled false only for the owner's own reminders. {@code
   *      dailyReminderEnabled} governs the CUSTOMER-facing reminder automation; an owner asking
   *      the admin agent to remind THEM of something is not that feature, and refusing it because
   *      a customer automation is switched off would be nonsense. Every other rule below still
   *      applies to them — future-only, the 30-day cap, the bot's timezone. */
  static Result schedule(
      Bot bot,
      ConversationId conversationId,
      String fireAtIso,
      String instruction,
      String menuDish,
      Instant now,
      OneShotReminderRepository reminders,
      IdGenerator ids,
      boolean requireRemindersEnabled) {
    if (requireRemindersEnabled && !bot.dailyReminderEnabled()) {
      return new Rejected(Reason.REMINDERS_DISABLED, null);
    }
    if (fireAtIso == null || fireAtIso.isBlank()) {
      return new Rejected(Reason.MISSING_FIRE_AT, null);
    }
    if (instruction == null || instruction.isBlank()) {
      return new Rejected(Reason.MISSING_INSTRUCTION, null);
    }

    ZoneId zone = bot.dailyReminderTimezone().map(ZoneId::of).orElse(bot.zone());
    LocalDateTime ldt;
    try {
      ldt = LocalDateTime.parse(fireAtIso);
    } catch (DateTimeParseException ex) {
      return new Rejected(Reason.INVALID_FIRE_AT_FORMAT, null);
    }

    // When the reminder is tied to a menu dish ("remind me on feijoada day"), resolve the date
    // from the weekly menu instead of trusting the caller's own weekday→date arithmetic — that
    // math is where the original bug was (it scheduled feijoada one day late). Only the caller's
    // time-of-day is trusted; the date is always looked up. Skip today if its fire time already
    // passed, so "next feijoada" lands on the upcoming serving, not one already gone.
    if (menuDish != null && !menuDish.isBlank()) {
      LocalTime fireTime = ldt.toLocalTime();
      LocalDate today = now.atZone(zone).toLocalDate();
      Instant todayFireAt = today.atTime(fireTime).atZone(zone).toInstant();
      LocalDate from = todayFireAt.isAfter(now) ? today : today.plusDays(1);
      Optional<LocalDate> valueDate = bot.nextValueDateFor(menuDish, from, (int) MAX_DAYS_OUT);
      if (valueDate.isEmpty()) {
        return new Rejected(Reason.MENU_DISH_NOT_FOUND, menuDish.trim());
      }
      ldt = valueDate.get().atTime(fireTime);
    }

    Instant fireAt = ldt.atZone(zone).toInstant();
    if (!fireAt.isAfter(now)) {
      return new Rejected(Reason.NOT_IN_FUTURE, null);
    }
    if (fireAt.isAfter(now.plusSeconds(MAX_DAYS_OUT * 86400L))) {
      return new Rejected(Reason.TOO_FAR_OUT, null);
    }

    OneShotReminder reminder = OneShotReminder.create(
        OneShotReminderId.of(ids.newId()), conversationId, fireAt, instruction.trim(), menuDish,
        now, !requireRemindersEnabled);
    reminders.save(reminder);

    return new Scheduled(reminder.id().value(), fireAt, zone);
  }
}
