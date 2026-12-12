package com.expressai.application.port.out;

import com.expressai.domain.entity.PendingAiTurn;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** The queue of AI turns waiting out their burst window. */
public interface PendingAiTurnRepository {

  /** Opens a burst window for this conversation, or extends an open one. {@code fire_at} becomes
   *  {@code min(now + idle, first_seen_at + max)} — the sliding idle timer, hard-capped so a
   *  customer who keeps typing cannot starve the turn indefinitely.
   *
   *  <p>Bumps {@code revision} and clears any claim: a message arriving while a turn is already
   *  running must re-arm the row, not wait out the stale-claim window.
   *
   *  <p>Concurrent webhook threads for the same conversation serialise on the row lock Postgres
   *  takes for {@code ON CONFLICT}. This must be atomic at the database, not in application code. */
  void enqueue(ConversationId id, BotId botId, Instant now, Duration idle, Duration max);

  /** Claims up to {@code batch} turns whose {@code fire_at} has passed, marking them claimed so a
   *  concurrent tick cannot take the same one. A row claimed longer than {@code reclaimAfter} ago
   *  is handed out again — the backstop for a worker that died mid-turn. */
  List<PendingAiTurn> claimDue(Instant now, Duration reclaimAfter, int batch);

  /** Removes a finished turn's row, but only if its {@code revision} still matches the claimed
   *  one. A mismatch means a message arrived mid-turn and re-armed the row; the row survives and
   *  that message gets its own turn.
   *
   *  <p>An unconditional delete here would silently drop that message — recorded as a bubble,
   *  never answered. */
  void completeIfUnchanged(ConversationId id, long revision);
}
