package com.expressai.persistence.spend;

import com.expressai.application.port.out.SpendReportRepository;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Aggregates for the admin spend report: one pass over each source table, every window summed
 *  with a FILTER clause. */
@Repository
public class JdbcSpendReportRepository implements SpendReportRepository {

  private static final String FEATURE_SPEND = """
      SELECT user_id, feature, estimated, (paid_by = 'OWNER') AS owner_paid,
             COALESCE(SUM(cost_micros) FILTER (WHERE occurred_at >= :today), 0)  AS today,
             COALESCE(SUM(cost_micros) FILTER (WHERE occurred_at >= :last7), 0)  AS last7,
             COALESCE(SUM(cost_micros) FILTER (WHERE occurred_at >= :last30), 0) AS last30,
             COALESCE(SUM(cost_micros) FILTER (WHERE occurred_at >= :month), 0)  AS mtd
      FROM usage_events
      WHERE occurred_at >= :earliest
      GROUP BY user_id, feature, estimated, (paid_by = 'OWNER')
      """;

  private static final String VOICE_SECONDS = """
      SELECT b.user_id, (v.paid_by = 'OWNER') AS owner_paid,
             COALESCE(SUM(v.duration_seconds) FILTER (WHERE v.started_at >= :today), 0)  AS today,
             COALESCE(SUM(v.duration_seconds) FILTER (WHERE v.started_at >= :last7), 0)  AS last7,
             COALESCE(SUM(v.duration_seconds) FILTER (WHERE v.started_at >= :last30), 0) AS last30,
             COALESCE(SUM(v.duration_seconds) FILTER (WHERE v.started_at >= :month), 0)  AS mtd
      FROM voice_calls v JOIN bots b ON b.id = v.bot_id
      WHERE v.started_at >= :earliest
      GROUP BY b.user_id, (v.paid_by = 'OWNER')
      """;

  private static final String ACCOUNTS = """
      SELECT u.id, u.email, u.plan, b.name AS bot_name
      FROM users u LEFT JOIN bots b ON b.user_id = u.id
      WHERE u.id IN (:ids) OR EXISTS (SELECT 1 FROM bots owned WHERE owned.user_id = u.id)
      ORDER BY u.id, b.created_at
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcSpendReportRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private static MapSqlParameterSource params(Windows w) {
    return new MapSqlParameterSource()
        .addValue("today", Timestamp.from(w.todayStart()))
        .addValue("last7", Timestamp.from(w.last7Start()))
        .addValue("last30", Timestamp.from(w.last30Start()))
        .addValue("month", Timestamp.from(w.monthStart()))
        .addValue("earliest", Timestamp.from(w.earliest()));
  }

  @Override
  public List<FeatureSpend> featureSpend(Windows windows) {
    return jdbc.query(FEATURE_SPEND, params(windows), (rs, i) -> new FeatureSpend(
        rs.getString("user_id"), rs.getString("feature"), rs.getLong("today"),
        rs.getLong("last7"), rs.getLong("last30"), rs.getLong("mtd"),
        rs.getBoolean("estimated"), rs.getBoolean("owner_paid")));
  }

  @Override
  public List<VoiceSeconds> voiceSeconds(Windows windows) {
    return jdbc.query(VOICE_SECONDS, params(windows), (rs, i) -> new VoiceSeconds(
        rs.getString("user_id"), rs.getLong("today"), rs.getLong("last7"),
        rs.getLong("last30"), rs.getLong("mtd"), rs.getBoolean("owner_paid")));
  }

  @Override
  public List<AccountInfo> accounts(Collection<String> spendingUserIds) {
    // IN () is a syntax error; a sentinel no user id can equal keeps one statement.
    Collection<String> userIds = spendingUserIds.isEmpty() ? List.of("") : spendingUserIds;
    Map<String, String[]> head = new LinkedHashMap<>();
    Map<String, List<String>> bots = new LinkedHashMap<>();
    jdbc.query(ACCOUNTS, new MapSqlParameterSource("ids", userIds), rs -> {
      String id = rs.getString("id");
      head.putIfAbsent(id, new String[] {rs.getString("email"), rs.getString("plan")});
      List<String> names = bots.computeIfAbsent(id, k -> new ArrayList<>());
      String bot = rs.getString("bot_name");
      if (bot != null) {
        names.add(bot);
      }
    });
    List<AccountInfo> result = new ArrayList<>();
    head.forEach((id, h) -> result.add(new AccountInfo(id, h[0], h[1], List.copyOf(bots.get(id)))));
    return result;
  }
}
