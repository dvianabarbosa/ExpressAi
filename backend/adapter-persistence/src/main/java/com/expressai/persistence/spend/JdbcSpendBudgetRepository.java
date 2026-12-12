package com.expressai.persistence.spend;

import com.expressai.application.port.out.SpendBudgetRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Month-to-date spend per account for the platform allowance: measured ledger rows paid by the
 *  platform (never the V117 estimates, never calls made with the owner's own key) and raw voice
 *  seconds of calls the platform paid for, one correlated sum each. */
@Repository
public class JdbcSpendBudgetRepository implements SpendBudgetRepository {

  private static final String SELECT = """
      SELECT u.id, u.email, u.plan, u.spend_cap_micros, u.platform_ai_grace_until,
             (SELECT b.language FROM bots b WHERE b.user_id = u.id
               ORDER BY b.created_at LIMIT 1) AS language,
             (SELECT COALESCE(SUM(e.cost_micros), 0) FROM usage_events e
               WHERE e.user_id = u.id AND e.occurred_at >= :month AND NOT e.estimated
                 AND e.paid_by = 'PLATFORM') AS metered,
             (SELECT COALESCE(SUM(v.duration_seconds), 0) FROM voice_calls v
               JOIN bots vb ON vb.id = v.bot_id
               WHERE vb.user_id = u.id AND v.started_at >= :month
                  AND v.paid_by = 'PLATFORM') AS voice_seconds
      FROM users u
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcSpendBudgetRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<AccountMonth> forBot(String botId, Instant monthStart) {
    return jdbc.query(SELECT + " WHERE u.id = (SELECT user_id FROM bots WHERE id = :botId)",
        params(monthStart).addValue("botId", botId), JdbcSpendBudgetRepository::map)
        .stream().findFirst();
  }

  @Override
  public Optional<AccountMonth> forUser(String userId, Instant monthStart) {
    return jdbc.query(SELECT + " WHERE u.id = :userId",
        params(monthStart).addValue("userId", userId), JdbcSpendBudgetRepository::map)
        .stream().findFirst();
  }

  @Override
  public List<AccountMonth> owners(Instant monthStart) {
    return jdbc.query(SELECT + " WHERE EXISTS (SELECT 1 FROM bots o WHERE o.user_id = u.id)",
        params(monthStart), JdbcSpendBudgetRepository::map);
  }

  private static MapSqlParameterSource params(Instant monthStart) {
    return new MapSqlParameterSource("month", Timestamp.from(monthStart));
  }

  private static AccountMonth map(ResultSet rs, int row) throws SQLException {
    long cap = rs.getLong("spend_cap_micros");
    Long capOverride = rs.wasNull() ? null : cap;
    Timestamp grace = rs.getTimestamp("platform_ai_grace_until");
    return new AccountMonth(rs.getString("id"), rs.getString("email"), rs.getString("plan"),
        capOverride, rs.getString("language"), rs.getLong("metered"),
        rs.getLong("voice_seconds"), grace == null ? null : grace.toInstant());
  }
}
