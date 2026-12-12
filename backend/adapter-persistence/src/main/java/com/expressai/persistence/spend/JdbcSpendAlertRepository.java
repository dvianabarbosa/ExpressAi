package com.expressai.persistence.spend;

import com.expressai.application.port.out.SpendAlertRepository;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSpendAlertRepository implements SpendAlertRepository {

  private static final String CLAIM = """
      INSERT INTO spend_alerts (user_id, kind, period, sent_at)
      VALUES (:userId, :kind, :period, :at)
      ON CONFLICT (user_id, kind, period) DO NOTHING
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcSpendAlertRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean claim(String userId, String kind, String period, Instant at) {
    return jdbc.update(CLAIM, new MapSqlParameterSource()
        .addValue("userId", userId)
        .addValue("kind", kind)
        .addValue("period", period)
        .addValue("at", Timestamp.from(at))) == 1;
  }
}
