package com.expressai.persistence.assistant;

import com.expressai.application.port.out.SupervisorRepository;
import com.expressai.domain.id.BotId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class JdbcSupervisorRepository implements SupervisorRepository {

  private static final ObjectMapper JSON = new ObjectMapper()
      .registerModule(new JavaTimeModule())
      .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
  private static final String WAKE_COLUMNS =
      "SELECT id, bot_id, status, events, local_date, first_event_at, due_at"
          + " FROM supervisor_wakes ";

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcSupervisorRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<BotId> botsWithActivitySince(Instant since) {
    return jdbc.query("""
        SELECT c.bot_id FROM messages m JOIN conversations c ON c.id = m.conversation_id
         WHERE m.created_at >= :since AND c.kind <> 'OWNER_ADMIN'
        UNION
        SELECT bot_id FROM voice_calls WHERE started_at >= :since
        UNION
        SELECT bot_id FROM payments WHERE completed_at >= :since
        """, Map.of("since", Timestamp.from(since)), (rs, i) -> BotId.of(rs.getString(1)));
  }

  @Override
  public Optional<State> findState(BotId botId) {
    return jdbc.query("SELECT * FROM supervisor_state WHERE bot_id = :bot",
        Map.of("bot", botId.value()),
        (rs, i) -> new State(botId,
            instant(rs, "handoff_cursor_at"), instant(rs, "unanswered_cursor_at"),
            instant(rs, "payment_cursor_at"), instant(rs, "urgent_handoff_cursor_at"),
            instant(rs, "urgent_unanswered_cursor_at"), instant(rs, "last_urgent_email_at")))
        .stream().findFirst();
  }

  @Override
  public void saveState(State s) {
    jdbc.update("""
        INSERT INTO supervisor_state (bot_id, handoff_cursor_at, unanswered_cursor_at,
            payment_cursor_at, urgent_handoff_cursor_at, urgent_unanswered_cursor_at,
            last_urgent_email_at)
        VALUES (:bot, :h, :u, :p, :uh, :uu, :last)
        ON CONFLICT (bot_id) DO UPDATE SET handoff_cursor_at = :h, unanswered_cursor_at = :u,
            payment_cursor_at = :p, urgent_handoff_cursor_at = :uh,
            urgent_unanswered_cursor_at = :uu, last_urgent_email_at = :last
        """,
        new MapSqlParameterSource()
            .addValue("bot", s.botId().value())
            .addValue("h", at(s.handoffCursor()))
            .addValue("u", at(s.unansweredCursor()))
            .addValue("p", at(s.paymentCursor()))
            .addValue("uh", at(s.urgentHandoffCursor()))
            .addValue("uu", at(s.urgentUnansweredCursor()))
            .addValue("last", at(s.lastUrgentEmailAt()), java.sql.Types.TIMESTAMP));
  }

  @Override
  public Optional<Wake> findWake(String id) {
    return wakes("WHERE id = :id", Map.of("id", id)).stream().findFirst();
  }

  @Override
  public Optional<Wake> findCollecting(BotId botId) {
    return wakes("WHERE bot_id = :bot AND status = 'COLLECTING'", Map.of("bot", botId.value()))
        .stream().findFirst();
  }

  @Override
  public void insertWake(Wake wake) {
    jdbc.update("""
        INSERT INTO supervisor_wakes (id, bot_id, status, events, local_date, first_event_at,
            due_at, claimed_at)
        VALUES (:id, :bot, :status, CAST(:events AS jsonb), :date, :first, :due, :claimed)
        """,
        new MapSqlParameterSource()
            .addValue("id", wake.id())
            .addValue("bot", wake.botId().value())
            .addValue("status", wake.status().name())
            .addValue("events", json(wake.events()))
            .addValue("date", Date.valueOf(wake.localDate()))
            .addValue("first", at(wake.firstEventAt()))
            .addValue("due", at(wake.dueAt()))
            .addValue("claimed",
                wake.status() == WakeStatus.RUNNING ? at(wake.firstEventAt()) : null,
                java.sql.Types.TIMESTAMP));
  }

  @Override
  public void updateEvents(String wakeId, List<WakeEvent> events) {
    jdbc.update("UPDATE supervisor_wakes SET events = CAST(:events AS jsonb) WHERE id = :id",
        Map.of("id", wakeId, "events", json(events)));
  }

  @Override
  public List<Wake> findDue(Instant now) {
    return wakes("WHERE status = 'COLLECTING' AND due_at <= :now ORDER BY due_at",
        Map.of("now", at(now)));
  }

  @Override
  public boolean claim(String wakeId, Instant now, LocalDate localDate) {
    return jdbc.update("UPDATE supervisor_wakes SET status = 'RUNNING', claimed_at = :now,"
        + " local_date = :date WHERE id = :id AND status = 'COLLECTING'",
        Map.of("id", wakeId, "now", at(now), "date", Date.valueOf(localDate))) == 1;
  }

  @Override
  public boolean skip(String wakeId, String reason, Instant now) {
    return jdbc.update("UPDATE supervisor_wakes SET status = 'SKIPPED', skip_reason = :reason,"
        + " finished_at = :now WHERE id = :id AND status = 'COLLECTING'",
        Map.of("id", wakeId, "reason", reason, "now", at(now))) == 1;
  }

  @Override
  public boolean finish(String wakeId, WakeStatus status, Instant now) {
    return jdbc.update("UPDATE supervisor_wakes SET status = :status, finished_at = :now"
        + " WHERE id = :id AND status = 'RUNNING'",
        Map.of("id", wakeId, "status", status.name(), "now", at(now))) == 1;
  }

  @Override
  public int countRuns(BotId botId, LocalDate localDate) {
    return jdbc.queryForObject("SELECT count(*) FROM supervisor_wakes WHERE bot_id = :bot"
        + " AND local_date = :date AND status IN ('RUNNING', 'DONE', 'FAILED')",
        Map.of("bot", botId.value(), "date", Date.valueOf(localDate)), Integer.class);
  }

  @Override
  public List<Wake> findRunningClaimedBefore(Instant cutoff) {
    return wakes("WHERE status = 'RUNNING' AND claimed_at < :cutoff",
        Map.of("cutoff", at(cutoff)));
  }

  @Override
  public boolean claimBrief(BotId botId, LocalDate localDate, Instant now) {
    return jdbc.update("INSERT INTO supervisor_briefs (bot_id, local_date, created_at)"
        + " VALUES (:bot, :date, :now) ON CONFLICT DO NOTHING",
        Map.of("bot", botId.value(), "date", Date.valueOf(localDate), "now", at(now))) == 1;
  }

  @Override
  public void releaseBrief(BotId botId, LocalDate localDate) {
    jdbc.update("DELETE FROM supervisor_briefs WHERE bot_id = :bot AND local_date = :date",
        Map.of("bot", botId.value(), "date", Date.valueOf(localDate)));
  }

  private List<Wake> wakes(String where, Map<String, ?> params) {
    return jdbc.query(WAKE_COLUMNS + where, params, (rs, i) -> new Wake(
        rs.getString("id"),
        BotId.of(rs.getString("bot_id")),
        WakeStatus.valueOf(rs.getString("status")),
        events(rs.getString("events")),
        rs.getDate("local_date").toLocalDate(),
        instant(rs, "first_event_at"),
        instant(rs, "due_at")));
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  private static Timestamp at(Instant instant) {
    return instant == null ? null : Timestamp.from(instant);
  }

  private static String json(List<WakeEvent> events) {
    try {
      return JSON.writeValueAsString(events);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("wake events are not serialisable", ex);
    }
  }

  private static List<WakeEvent> events(String json) {
    try {
      return JSON.readValue(json, new TypeReference<List<WakeEvent>>() {});
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("unreadable wake events", ex);
    }
  }
}
