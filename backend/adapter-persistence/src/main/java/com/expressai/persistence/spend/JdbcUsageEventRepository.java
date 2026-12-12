package com.expressai.persistence.spend;

import com.expressai.application.port.out.UsageEventRepository;
import com.expressai.application.spend.UsageRecord;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Appends to {@code usage_events}. The account is resolved from the bot in the same statement, so
 *  metering costs one round-trip and never loads a Bot aggregate. */
@Repository
public class JdbcUsageEventRepository implements UsageEventRepository {

  private static final String INSERT = """
      INSERT INTO usage_events (occurred_at, bot_id, user_id, feature, provider, model,
          input_tokens, output_tokens, cache_read_tokens, cache_write_tokens, web_searches,
          units, cost_micros, paid_by)
      VALUES (:at, :botId, (SELECT user_id FROM bots WHERE id = :botId), :feature, :provider,
          :model, :input, :output, :cacheRead, :cacheWrite, :webSearches, :units, :cost, :paidBy)
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcUsageEventRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void append(Instant occurredAt, String botId, UsageRecord usage, long costMicros) {
    jdbc.update(INSERT, new MapSqlParameterSource()
        .addValue("at", Timestamp.from(occurredAt))
        .addValue("botId", botId, java.sql.Types.VARCHAR)
        .addValue("feature", usage.feature().name())
        .addValue("provider", truncate(usage.provider(), 16))
        .addValue("model", truncate(usage.model(), 64))
        .addValue("input", usage.inputTokens())
        .addValue("output", usage.outputTokens())
        .addValue("cacheRead", usage.cacheReadTokens())
        .addValue("cacheWrite", usage.cacheWriteTokens())
        .addValue("webSearches", usage.webSearches())
        .addValue("units", usage.units())
        .addValue("cost", costMicros)
        .addValue("paidBy", usage.paidBy().name()));
  }

  private static String truncate(String value, int max) {
    return value.length() <= max ? value : value.substring(0, max);
  }
}
