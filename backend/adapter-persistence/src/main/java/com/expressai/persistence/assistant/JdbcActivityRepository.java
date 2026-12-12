package com.expressai.persistence.assistant;

import com.expressai.application.port.out.ActivityRepository;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcActivityRepository implements ActivityRepository {

  /** One row per conversation still waiting: the oldest customer message after the last reply
   *  that actually left (a failed send, a broadcast or a call log answers nobody). */
  private static final String UNANSWERED = """
      SELECT c.bot_id, c.id AS conversation_id, c.channel::text AS channel, u.at
        FROM conversations c
        JOIN LATERAL (
          SELECT min(m.created_at) AS at
            FROM messages m
           WHERE m.conversation_id = c.id AND m.role = 'USER' AND m.origin IS NULL
             AND m.created_at > COALESCE((
                   SELECT max(r.created_at)
                     FROM messages r
                    WHERE r.conversation_id = c.id AND r.role <> 'USER'
                      AND r.delivery_status <> 'FAILED'
                      AND (r.origin IS NULL OR r.origin NOT IN ('BULK', 'CALL_LOG'))),
                 '-infinity'::timestamptz)
        ) u ON u.at IS NOT NULL
       WHERE c.bot_id = :botId AND c.kind <> 'OWNER_ADMIN'
         AND c.hidden_at IS NULL AND c.bot_paused_at IS NULL
         AND u.at <= :waitingSince
      """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcActivityRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Count> counts(BotId botId, ZoneId zone, LocalDate fromDay, LocalDate toDay,
      Set<ActivityKind> kinds, GroupBy groupBy, Instant now) {
    ActivityRepository.requireValidPeriod(fromDay, toDay);
    if (kinds.isEmpty()) {
      return List.of();
    }
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("botId", botId.value())
        .addValue("zone", zone.getId())
        .addValue("from", Timestamp.from(fromDay.atStartOfDay(zone).toInstant()))
        .addValue("to", Timestamp.from(toDay.plusDays(1).atStartOfDay(zone).toInstant()))
        .addValue("kinds", kinds.stream().map(Enum::name).toList())
        .addValue("waitingSince", Timestamp.from(now.minus(UNANSWERED_AFTER)));

    List<Count> result = new ArrayList<>();
    result.addAll(grouped(
        "SELECT bot_id, channel, kind, at FROM assistant_activity WHERE bot_id = :botId",
        groupBy, params));
    if (kinds.contains(ActivityKind.UNANSWERED_CUSTOMER)) {
      result.addAll(grouped(
          "SELECT bot_id, channel, 'UNANSWERED_CUSTOMER' AS kind, at FROM (" + UNANSWERED + ") w",
          groupBy, params));
    }
    return result;
  }

  private List<Count> grouped(String source, GroupBy groupBy, MapSqlParameterSource params) {
    String channel = groupBy.byChannel() ? "a.channel" : "NULL::text";
    String day = groupBy.byDay() ? "(a.at AT TIME ZONE :zone)::date" : "NULL::date";
    String sql = "SELECT a.kind, " + channel + " AS channel, " + day + " AS day, count(*) AS n"
        + " FROM (" + source + ") a"
        + " WHERE a.at >= :from AND a.at < :to AND a.kind IN (:kinds)"
        + " GROUP BY 1, 2, 3 ORDER BY 3, 1, 2";
    return jdbc.query(sql, params, (rs, i) -> new Count(
        ActivityKind.valueOf(rs.getString("kind")),
        rs.getString("channel") == null ? null : ActivityChannel.valueOf(rs.getString("channel")),
        rs.getObject("day", LocalDate.class),
        rs.getLong("n")));
  }

  @Override
  public List<ReadTarget> conversationsToRead(BotId botId, Instant from, Instant to,
      ActivityChannel channel, boolean flaggedOnly, Set<ConversationId> only, int limit) {
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("botId", botId.value())
        .addValue("from", Timestamp.from(from))
        .addValue("to", Timestamp.from(to))
        .addValue("limit", limit);
    StringBuilder sql = new StringBuilder("""
        SELECT c.id, c.channel::text AS channel,
               COALESCE(NULLIF(c.contact_name, ''), NULLIF(c.display_phone, ''),
                        split_part(c.whatsapp_jid, '@', 1)) AS contact
          FROM conversations c
          JOIN LATERAL (SELECT max(m.created_at) AS at FROM messages m
                         WHERE m.conversation_id = c.id
                           AND m.created_at >= :from AND m.created_at < :to) l
            ON l.at IS NOT NULL
         WHERE c.bot_id = :botId AND c.kind <> 'OWNER_ADMIN'
           AND c.hidden_at IS NULL
        """);
    if (channel != null) {
      sql.append(" AND c.channel = :channel");
      params.addValue("channel", channel.name());
    }
    if (flaggedOnly) {
      sql.append(" AND c.flagged_at IS NOT NULL");
    }
    if (!only.isEmpty()) {
      sql.append(" AND c.id IN (:only)");
      params.addValue("only", only.stream().map(ConversationId::value).toList());
    }
    sql.append(" ORDER BY l.at DESC LIMIT :limit");
    return jdbc.query(sql.toString(), params, (rs, i) -> new ReadTarget(
        ConversationId.of(rs.getString("id")),
        ActivityChannel.valueOf(rs.getString("channel")),
        rs.getString("contact")));
  }

  @Override
  public List<Event> events(BotId botId, ActivityKind kind, Instant after, Instant upTo) {
    return jdbc.query("""
        SELECT conversation_id, channel, at FROM assistant_activity
         WHERE bot_id = :bot AND kind = :kind AND at > :after AND at <= :upTo
         ORDER BY at
        """,
        new MapSqlParameterSource()
            .addValue("bot", botId.value())
            .addValue("kind", kind.name())
            .addValue("after", Timestamp.from(after))
            .addValue("upTo", Timestamp.from(upTo)),
        (rs, row) -> new Event(
            ConversationId.of(rs.getString("conversation_id")),
            ActivityChannel.valueOf(rs.getString("channel")),
            rs.getTimestamp("at").toInstant()));
  }

  @Override
  public boolean pausedByHandoffOrSupervisor(ConversationId conversationId, Instant pausedAt) {
    // Both writers stamp their record with the very instant they pause at, so equality is exact;
    // anything that paused or re-paused afterwards moved bot_paused_at.
    return Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT (EXISTS (SELECT 1 FROM messages m
                         WHERE m.conversation_id = :id AND m.origin = 'HANDOFF'
                           AND m.created_at = :at)
             OR EXISTS (SELECT 1 FROM owner_action_log l
                         WHERE l.target_conversation_id = :id AND l.actor = 'SUPERVISOR'
                           AND l.tool = 'pause_conversation' AND l.settled_at = :at))
           AND NOT EXISTS (SELECT 1 FROM messages h
                            WHERE h.conversation_id = :id AND (h.role = 'OWNER' OR h.manual_reply)
                              AND h.created_at >= :at)
        """,
        new MapSqlParameterSource()
            .addValue("id", conversationId.value())
            .addValue("at", Timestamp.from(pausedAt)),
        Boolean.class));
  }

  @Override
  public List<Unanswered> unanswered(BotId botId, Instant now) {
    MapSqlParameterSource params = new MapSqlParameterSource()
        .addValue("botId", botId.value())
        .addValue("waitingSince", Timestamp.from(now.minus(UNANSWERED_AFTER)));
    return jdbc.query(UNANSWERED + " ORDER BY u.at", params, (rs, i) -> new Unanswered(
        ConversationId.of(rs.getString("conversation_id")),
        ActivityChannel.valueOf(rs.getString("channel")),
        rs.getTimestamp("at").toInstant()));
  }
}
