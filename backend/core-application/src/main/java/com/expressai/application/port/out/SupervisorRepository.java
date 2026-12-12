package com.expressai.application.port.out;

import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** What the supervisor has already looked at, the wakes it owes and the briefs it has sent. */
public interface SupervisorRepository {

  /** The newest thing seen per source, for wakes and (separately) for urgent emails. */
  record State(BotId botId, Instant handoffCursor, Instant unansweredCursor, Instant paymentCursor,
      Instant urgentHandoffCursor, Instant urgentUnansweredCursor, Instant lastUrgentEmailAt) {

    public static State startingAt(BotId botId, Instant at) {
      return new State(botId, at, at, at, at, at, null);
    }
  }

  record WakeEvent(ActivityKind kind, String conversationId, ActivityChannel channel,
      Instant at) {}

  enum WakeStatus { COLLECTING, RUNNING, DONE, SKIPPED, FAILED }

  record Wake(String id, BotId botId, WakeStatus status, List<WakeEvent> events,
      LocalDate localDate, Instant firstEventAt, Instant dueAt) {}

  /** Bots with a customer message, call or payment since {@code since}. */
  List<BotId> botsWithActivitySince(Instant since);

  Optional<State> findState(BotId botId);

  void saveState(State state);

  Optional<Wake> findWake(String id);

  Optional<Wake> findCollecting(BotId botId);

  void insertWake(Wake wake);

  void updateEvents(String wakeId, List<WakeEvent> events);

  List<Wake> findDue(Instant now);

  /** COLLECTING to RUNNING. False means another run took it. */
  boolean claim(String wakeId, Instant now, LocalDate localDate);

  /** COLLECTING to SKIPPED. */
  boolean skip(String wakeId, String reason, Instant now);

  /** RUNNING to DONE or FAILED. */
  boolean finish(String wakeId, WakeStatus status, Instant now);

  /** How many wakes that reached a model count against {@code localDate}'s budget. */
  int countRuns(BotId botId, LocalDate localDate);

  List<Wake> findRunningClaimedBefore(Instant cutoff);

  /** False when that date's brief is already taken. */
  boolean claimBrief(BotId botId, LocalDate localDate, Instant now);

  void releaseBrief(BotId botId, LocalDate localDate);
}
