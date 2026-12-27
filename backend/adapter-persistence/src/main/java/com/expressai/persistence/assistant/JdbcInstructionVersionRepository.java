package com.expressai.persistence.assistant;

import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.id.BotId;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcInstructionVersionRepository implements InstructionVersionRepository {
  private static final String SELECT = "SELECT id, bot_id, body, source, created_at"
      + " FROM bot_instruction_versions WHERE bot_id = :bot";
  private static final String ORDER = " ORDER BY created_at DESC, ordinal DESC";
  private static final RowMapper<InstructionVersion> ROW = (rs, i) -> new InstructionVersion(
      rs.getString("id"), BotId.of(rs.getString("bot_id")), rs.getString("body"),
      Source.valueOf(rs.getString("source")), rs.getTimestamp("created_at").toInstant());

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcInstructionVersionRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void insert(InstructionVersion v) {
    jdbc.update("""
        INSERT INTO bot_instruction_versions (id, bot_id, body, source, created_at)
        VALUES (:id, :bot, :body, :source, :at)
        """, Map.of("id", v.id(), "bot", v.botId().value(), "body", v.body(),
            "source", v.source().name(), "at", Timestamp.from(v.createdAt())));
  }

  @Override
  public void replaceSource(BotId bot, String id, Source source) {
    int updated = jdbc.update(
        "UPDATE bot_instruction_versions SET source = :source WHERE bot_id = :bot AND id = :id",
        Map.of("bot", bot.value(), "id", id, "source", source.name()));
    if (updated != 1) throw new IllegalStateException("Instruction version missing");
  }

  @Override
  public List<InstructionVersion> recent(BotId bot, int limit) {
    return jdbc.query(SELECT + ORDER + " LIMIT :limit", Map.of("bot", bot.value(), "limit", limit), ROW);
  }

  @Override
  public Optional<InstructionVersion> find(BotId bot, String id) {
    return jdbc.query(SELECT + " AND id = :id", Map.of("bot", bot.value(), "id", id), ROW)
        .stream().findFirst();
  }

  @Override
  public void trim(BotId bot, int keep) {
    jdbc.update("DELETE FROM bot_instruction_versions WHERE id IN ("
        + "SELECT id FROM bot_instruction_versions WHERE bot_id = :bot" + ORDER + " OFFSET :keep)",
        Map.of("bot", bot.value(), "keep", keep));
  }
}
