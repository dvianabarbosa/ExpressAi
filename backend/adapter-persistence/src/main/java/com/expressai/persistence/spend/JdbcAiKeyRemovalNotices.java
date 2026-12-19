package com.expressai.persistence.spend;

import com.expressai.application.port.out.AiKeyRemovalNotices;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code ai_key_removal_notices}: who had an AI key when keys were removed, and whether they were
 *  told. The account's language is its first bot's, like the spend emails. */
@Repository
public class JdbcAiKeyRemovalNotices implements AiKeyRemovalNotices {

  private static final String UNNOTIFIED = """
      SELECT n.user_id, u.email, n.providers,
             (SELECT b.language FROM bots b WHERE b.user_id = n.user_id
               ORDER BY b.created_at LIMIT 1) AS language
      FROM ai_key_removal_notices n
      JOIN users u ON u.id = n.user_id
      WHERE n.notified_at IS NULL
      ORDER BY n.created_at, n.user_id
      """;

  private static final String CLAIM = """
      UPDATE ai_key_removal_notices SET notified_at = :at
      WHERE user_id = :userId AND notified_at IS NULL
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcAiKeyRemovalNotices(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Pending> unnotified() {
    return jdbc.query(UNNOTIFIED, (rs, row) -> new Pending(rs.getString("user_id"),
        rs.getString("email"), rs.getString("language"),
        List.of(rs.getString("providers").split(","))));
  }

  @Override
  public boolean claim(String userId, Instant at) {
    return jdbc.update(CLAIM, new MapSqlParameterSource()
        .addValue("userId", userId)
        .addValue("at", Timestamp.from(at))) == 1;
  }
}
