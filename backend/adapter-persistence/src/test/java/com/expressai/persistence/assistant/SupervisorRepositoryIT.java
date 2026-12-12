package com.expressai.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.SupervisorRepository;
import com.expressai.application.port.out.SupervisorRepository.State;
import com.expressai.application.port.out.SupervisorRepository.Wake;
import com.expressai.application.port.out.SupervisorRepository.WakeEvent;
import com.expressai.application.port.out.SupervisorRepository.WakeStatus;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(JdbcSupervisorRepository.class)
class SupervisorRepositoryIT extends AbstractPostgresIntegrationTest {

  private static final Instant T = Instant.parse("2026-12-08T10:00:00Z");
  private static final LocalDate DAY = LocalDate.parse("2026-12-08");

  @Autowired SupervisorRepository supervision;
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
  void aWakeKeepsItsEventsAndIsClaimedOnce() {
    String id = "w_" + run;
    WakeEvent event = new WakeEvent(ActivityKind.HANDOFF, "c_1", ActivityChannel.WHATSAPP, T);
    supervision.insertWake(
        new Wake(id, bot, WakeStatus.COLLECTING, List.of(event), DAY, T, T.plusSeconds(300)));
    supervision.updateEvents(id, List.of(event, event));

    assertThat(supervision.findCollecting(bot)).get()
        .extracting(Wake::events).isEqualTo(List.of(event, event));
    assertThat(supervision.findDue(T.plusSeconds(299))).extracting(Wake::id).doesNotContain(id);
    assertThat(supervision.findDue(T.plusSeconds(300))).extracting(Wake::id).contains(id);
    assertThat(supervision.countRuns(bot, DAY)).isZero();
    assertThat(supervision.claim(id, T, DAY)).isTrue();
    assertThat(supervision.claim(id, T, DAY)).isFalse();
    assertThat(supervision.skip(id, "late", T)).isFalse();
    assertThat(supervision.countRuns(bot, DAY)).isEqualTo(1);
    assertThat(supervision.findRunningClaimedBefore(T.plusSeconds(1)))
        .extracting(Wake::id).contains(id);
    assertThat(supervision.finish(id, WakeStatus.DONE, T)).isTrue();
    assertThat(supervision.countRuns(bot, DAY)).isEqualTo(1);
  }

  @Test
  void cursorsRoundTripAndABriefIsClaimedOncePerDay() {
    assertThat(supervision.findState(bot)).isEmpty();
    supervision.saveState(State.startingAt(bot, T));
    State moved = new State(bot, T.plusSeconds(1), T.plusSeconds(2), T.plusSeconds(3),
        T.plusSeconds(4), T.plusSeconds(5), T.plusSeconds(6));
    supervision.saveState(moved);
    assertThat(supervision.findState(bot)).contains(moved);

    assertThat(supervision.claimBrief(bot, DAY, T)).isTrue();
    assertThat(supervision.claimBrief(bot, DAY, T)).isFalse();
    supervision.releaseBrief(bot, DAY);
    assertThat(supervision.claimBrief(bot, DAY, T)).isTrue();
    assertThat(supervision.botsWithActivitySince(T)).doesNotContain(bot);
  }
}
