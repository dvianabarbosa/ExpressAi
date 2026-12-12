package com.expressai.persistence.idempotency;

import com.expressai.application.port.out.IdempotencyStore;
import com.expressai.domain.id.BotId;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on purpose: a claim must commit on its own, immediately, so a concurrent duplicate
 * sees it. {@code INSERT … ON CONFLICT DO NOTHING} on the primary key is the atomic arbiter.
 */
@Repository
public class IdempotencyStoreAdapter implements IdempotencyStore {

  static final Duration TTL = Duration.ofHours(24);
  /** An unfinished claim older than this is treated as abandoned (crash, or unknown outcome). */
  static final Duration STALE_IN_PROGRESS = Duration.ofMinutes(5);

  private final JdbcTemplate jdbc;

  public IdempotencyStoreAdapter(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Claim claim(BotId botId, String key, String fingerprint, Instant now) {
    jdbc.update(
        "DELETE FROM api_idempotency_keys WHERE bot_id = ? AND idem_key = ? "
            + "AND (created_at < ? OR (response_id IS NULL AND created_at < ?))",
        botId.value(), key, Timestamp.from(now.minus(TTL)),
        Timestamp.from(now.minus(STALE_IN_PROGRESS)));
    int inserted = jdbc.update(
        "INSERT INTO api_idempotency_keys (bot_id, idem_key, fingerprint, created_at) "
            + "VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
        botId.value(), key, fingerprint, Timestamp.from(now));
    if (inserted == 1) {
      return new Claim(Outcome.CLAIMED, null);
    }
    List<Claim> rows = jdbc.query(
        "SELECT fingerprint, response_id FROM api_idempotency_keys "
            + "WHERE bot_id = ? AND idem_key = ?",
        (rs, i) -> {
          if (!fingerprint.equals(rs.getString(1))) {
            return new Claim(Outcome.MISMATCH, null);
          }
          String responseId = rs.getString(2);
          return responseId == null
              ? new Claim(Outcome.IN_PROGRESS, null)
              : new Claim(Outcome.REPLAY, responseId);
        },
        botId.value(), key);
    // The row vanished between insert and select (released by its owner): let the caller retry.
    return rows.isEmpty() ? new Claim(Outcome.IN_PROGRESS, null) : rows.get(0);
  }

  @Override
  public void complete(BotId botId, String key, String responseId) {
    jdbc.update(
        "UPDATE api_idempotency_keys SET response_id = ? WHERE bot_id = ? AND idem_key = ?",
        responseId, botId.value(), key);
  }

  @Override
  public void release(BotId botId, String key) {
    jdbc.update(
        "DELETE FROM api_idempotency_keys WHERE bot_id = ? AND idem_key = ? "
            + "AND response_id IS NULL",
        botId.value(), key);
  }
}
