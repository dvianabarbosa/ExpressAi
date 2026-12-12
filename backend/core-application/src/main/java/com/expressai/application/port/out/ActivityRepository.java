package com.expressai.application.port.out;

import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/** Exact counts of one assistant's channel activity, read from what the channels already store. */
public interface ActivityRepository {

  /** The longest period a count may cover. */
  int MAX_DAYS = 366;

  /** How long a customer waits before counting as unanswered. */
  Duration UNANSWERED_AFTER = Duration.ofMinutes(10);

  enum GroupBy {
    CHANNEL,
    DAY,
    CHANNEL_AND_DAY;

    public boolean byChannel() {
      return this != DAY;
    }

    public boolean byDay() {
      return this != CHANNEL;
    }
  }

  /** {@code channel} / {@code day} are null when the grouping does not ask for them. */
  record Count(ActivityKind kind, ActivityChannel channel, LocalDate day, long count) {}

  /** A customer still waiting for a reply, one per conversation, from their oldest unanswered
   *  message. */
  record Unanswered(ConversationId conversationId, ActivityChannel channel, Instant since) {}

  /**
   * Counts for {@code [fromDay 00:00, toDay 24:00]} on the clock of {@code zone}. Rows with a zero
   * count are absent. {@code now} decides which customers are unanswered.
   *
   * @throws IllegalArgumentException when the period is reversed or longer than {@link #MAX_DAYS}
   */
  List<Count> counts(BotId botId, ZoneId zone, LocalDate fromDay, LocalDate toDay,
      Set<ActivityKind> kinds, GroupBy groupBy, Instant now);

  /** Customers unanswered at {@code now}, oldest first. */
  List<Unanswered> unanswered(BotId botId, Instant now);

  /** One conversation worth reading; {@code contact} is customer-supplied. */
  record ReadTarget(ConversationId conversationId, ActivityChannel channel, String contact) {}

  /**
   * Customer conversations of this assistant with a message in {@code [from, to)}, most recently
   * active first. {@code channel} null means any; {@code only} non-empty restricts to those ids,
   * and an id belonging to another assistant is simply not returned.
   */
  List<ReadTarget> conversationsToRead(BotId botId, Instant from, Instant to,
      ActivityChannel channel, boolean flaggedOnly, Set<ConversationId> only, int limit);

  /** Whether the pause stamped {@code pausedAt} came from a handoff or from the supervisor and no
   *  person has replied since. Any other pause is the owner's, and only the owner lifts it. */
  boolean pausedByHandoffOrSupervisor(ConversationId conversationId, Instant pausedAt);

  /** One journal entry. */
  record Event(ConversationId conversationId, ActivityChannel channel, Instant at) {}

  /** The entries of one kind with {@code after < at <= upTo}, oldest first. */
  List<Event> events(BotId botId, ActivityKind kind, Instant after, Instant upTo);

  static void requireValidPeriod(LocalDate fromDay, LocalDate toDay) {
    if (toDay.isBefore(fromDay)) {
      throw new IllegalArgumentException("the period ends before it starts");
    }
    if (fromDay.plusDays(MAX_DAYS).compareTo(toDay) <= 0) {
      throw new IllegalArgumentException("the longest period is " + MAX_DAYS + " days");
    }
  }
}
