package com.expressai.application.port.out;

import com.expressai.domain.id.BotId;
import java.time.Instant;

/** Durable idempotency records for the public API (24 h). A key is claimed atomically before the
 *  side effect, completed with the response, and released when the side effect provably did not
 *  happen. */
public interface IdempotencyStore {

  Claim claim(BotId botId, String key, String fingerprint, Instant now);

  /** Marks the claim DONE and stores the response so replays return it verbatim. */
  void complete(BotId botId, String key, String responseId);

  /** Drops an unfinished claim so a retry can send. */
  void release(BotId botId, String key);

  enum Outcome {
    /** First sight of the key: the caller owns the send. */
    CLAIMED,
    /** Already done with the same request: return {@link Claim#responseId()}. */
    REPLAY,
    /** Same key, different request body. */
    MISMATCH,
    /** Another request holds the key and has not finished. */
    IN_PROGRESS
  }

  record Claim(Outcome outcome, String responseId) {}
}
