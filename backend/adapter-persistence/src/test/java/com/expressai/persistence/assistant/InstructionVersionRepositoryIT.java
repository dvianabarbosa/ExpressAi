package com.expressai.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.application.port.out.InstructionVersionRepository;
import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.domain.entity.AssistantProposal.Kind;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.entity.InstructionVersion.Source;
import com.expressai.domain.entity.InstructionVersion;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.owneraction.OwnerActionLogRepositoryAdapter;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({JdbcInstructionVersionRepository.class, AssistantProposalRepositoryAdapter.class,
    OwnerActionLogRepositoryAdapter.class})
class InstructionVersionRepositoryIT extends AbstractPostgresIntegrationTest {

  private static final Instant T = Instant.parse("2026-12-08T10:00:00Z");

  @Autowired InstructionVersionRepository versions;
  @Autowired AssistantProposalRepository proposals;
  @Autowired OwnerActionLogRepository ledger;
  @Autowired EntityManager entities;
  @Autowired NamedParameterJdbcTemplate jdbc;

  private final String run = Long.toString(System.nanoTime());
  private BotId bot;

  @BeforeEach
  void seed() {
    bot = BotId.of("b_sr_" + run);
    jdbc.update("INSERT INTO users (id, email, created_at, updated_at) VALUES (:id, :e, :t, :t)",
        Map.of("id", "u_sr_" + run, "e", run + "@sr.example", "t", Timestamp.from(T)));
    jdbc.update("INSERT INTO bots (id, user_id, name, personality, status, created_at, updated_at)"
        + " VALUES (:id, :u, 'L', 'p', 'DISCONNECTED', :t, :t)",
        Map.of("id", bot.value(), "u", "u_sr_" + run, "t", Timestamp.from(T)));
  }

  @Test
  void newestFirstIncludingTiesScopedTrimAndCascade() {
    BotId other = BotId.of("other_" + run);
    jdbc.update("INSERT INTO bots (id, user_id, name, personality, created_at, updated_at)"
        + " VALUES (:id, :u, 'L', 'p', :t, :t)",
        Map.of("id", other.value(), "u", "u_sr_" + run, "t", Timestamp.from(T)));
    versions.insert(new InstructionVersion("other", other, "other", Source.OWNER, T));
    for (int i = 0; i < 52; i++) {
      versions.insert(new InstructionVersion("v" + i, bot, "text " + i, Source.MANAGER,
          T.plusSeconds(i / 2)));
    }
    assertThat(versions.recent(bot, 1)).containsExactly(
        new InstructionVersion("v51", bot, "text 51", Source.MANAGER, T.plusSeconds(25)));
    assertThat(versions.find(bot, "other")).isEmpty();
    versions.trim(bot, 50);
    var kept = versions.recent(bot, 100);
    assertThat(kept).hasSize(50);
    assertThat(kept.getLast().id()).isEqualTo("v2");
    assertThat(versions.find(bot, "v1")).isEmpty();
    versions.replaceSource(bot, "v51", Source.RESTORE);
    assertThat(versions.find(bot, "v51").orElseThrow().source()).isEqualTo(Source.RESTORE);
    jdbc.update("DELETE FROM bots WHERE id = :id", Map.of("id", bot.value()));
    assertThat(versions.recent(bot, 100)).isEmpty();
    assertThat(versions.recent(other, 100)).hasSize(1);
  }

  @Test
  void proposalKindsAndLongSummariesRoundTripThroughBothStores() {
    ConversationId thread = ConversationId.of("thread_" + run);
    jdbc.update("INSERT INTO conversations (id, bot_id, whatsapp_jid, channel, kind, created_at, updated_at)"
        + " VALUES (:id, :bot, :id, 'DASHBOARD', 'OWNER_ADMIN', :at, :at)",
        Map.of("id", thread.value(), "bot", bot.value(), "at", Timestamp.from(T)));
    String summary = "Before " + "x".repeat(25_000) + " After " + "y".repeat(20_000);
    var kinds = List.of(Kind.EDIT_INSTRUCTIONS, Kind.RESTORE_INSTRUCTIONS, Kind.CHANGE_SETTINGS);
    for (Kind kind : kinds) {
      proposals.insert(AssistantProposal.pending(kind.name(), bot, thread, kind,
          Map.of("changes", List.of(Map.of("before", "a", "after", "b"))), summary, T));
      ledger.append(new OwnerActionRecord(kind.name(), thread, kind.tool(), summary,
          OwnerActionRecord.Status.EXECUTED, null, T));
    }
    entities.flush();
    entities.clear();
    var pending = proposals.findPendingByThread(thread);
    assertThat(pending).extracting(AssistantProposal::kind).containsExactlyInAnyOrderElementsOf(kinds);
    assertThat(pending).extracting(AssistantProposal::summary).containsOnly(summary);
    var records = ledger.recentByConversation(thread, 5);
    assertThat(records).hasSize(3).extracting(OwnerActionRecord::summary).containsOnly(summary);
    assertThat(records).extracting(OwnerActionRecord::tool)
        .containsExactlyInAnyOrderElementsOf(kinds.stream().map(Kind::tool).toList());
  }
}
