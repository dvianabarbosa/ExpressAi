package com.expressai.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.expressai.application.port.out.ActivityRepository;
import com.expressai.application.port.out.ActivityRepository.Count;
import com.expressai.application.port.out.ActivityRepository.GroupBy;
import com.expressai.domain.enums.ActivityChannel;
import com.expressai.domain.enums.ActivityKind;
import com.expressai.domain.id.BotId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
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
@Import(JdbcActivityRepository.class)
class ActivityJournalIT extends AbstractPostgresIntegrationTest {

  private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
  private static final Instant T = Instant.parse("2026-12-01T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
  private static final EnumSet<ActivityKind> ALL = EnumSet.allOf(ActivityKind.class);

  @Autowired ActivityRepository activity;
  @Autowired NamedParameterJdbcTemplate jdbc;

  private final String run = Long.toString(System.nanoTime());
  private String owner;
  private String bot;
  private int sequence;

  @BeforeEach
  void seedBot() {
    owner = "u_" + run;
    sql("INSERT INTO users (id, email, created_at, updated_at) VALUES (:id, :e, :t, :t)",
        Map.of("id", owner, "e", owner + "@example.com", "t", at(T)));
    bot = newBot("b_" + run);
  }

  @Test
  void everySourceLandsWithItsKindAndChannelAndOwnerAndTestThreadsDoNot() {
    String wa = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(wa, "USER", T, null, false, "SENT");
    message(wa, "ASSISTANT", T.plusSeconds(10), null, false, "SENT");
    message(wa, "ASSISTANT", T.plusSeconds(20), null, true, "SENT"); // dashboard reply
    message(wa, "OWNER", T.plusSeconds(30), null, false, "SENT"); // phone echo
    message(wa, "ASSISTANT", T.plusSeconds(40), "BULK", false, "SENT");
    message(wa, "ASSISTANT", T.plusSeconds(50), "CALL_LOG", false, "SENT");
    message(wa, "USER", T.plusSeconds(7200), null, false, "SENT"); // back after two hours
    message(wa, "USER", T.plusSeconds(7210), "HANDOFF", false, "SENT");
    voiceCall(wa, T.plusSeconds(60));
    payment(wa, "COMPLETED", T.plusSeconds(70));
    payment(wa, "PENDING", T.plusSeconds(71));
    String instagram = conversation(bot, "INSTAGRAM", "CUSTOMER");
    message(instagram, "ASSISTANT", T, null, false, "SENT");

    String ownerThread = conversation(bot, "DASHBOARD", "OWNER_ADMIN");
    message(ownerThread, "USER", T, null, false, "SENT");
    supervisorAction(ownerThread, wa, "SUPERVISOR", T.plusSeconds(80));
    supervisorAction(ownerThread, wa, "OWNER", T.plusSeconds(81));

    List<Map<String, Object>> rows = jdbc.queryForList(
        "SELECT kind, channel, conversation_id FROM assistant_activity WHERE bot_id = :b",
        Map.of("b", bot));

    assertThat(rows)
        .extracting(r -> r.get("kind"), r -> r.get("channel"))
        .containsExactlyInAnyOrder(
            tuple("CUSTOMER_MESSAGE", "WHATSAPP"),
            tuple("CUSTOMER_MESSAGE", "WHATSAPP"),
            tuple("ASSISTANT_REPLY", "WHATSAPP"),
            tuple("ASSISTANT_REPLY", "INSTAGRAM"),
            tuple("OWNER_REPLY", "WHATSAPP"),
            tuple("OWNER_REPLY", "WHATSAPP"),
            tuple("BULK_SEND", "WHATSAPP"),
            tuple("HANDOFF", "WHATSAPP"),
            tuple("NEW_CUSTOMER", "WHATSAPP"),
            tuple("RETURNING_CUSTOMER", "WHATSAPP"),
            tuple("VOICE_CALL", "VOICE"),
            tuple("PAID_ORDER", "WHATSAPP"),
            tuple("SUPERVISOR_ACTION", "WHATSAPP"));
    assertThat(rows).extracting(r -> r.get("conversation_id")).containsOnly(wa, instagram);
  }

  @Test
  void countsEqualADirectCountOfTheStoredReplies() {
    String wa = conversation(bot, "WHATSAPP", "CUSTOMER");
    String instagram = conversation(bot, "INSTAGRAM", "CUSTOMER");
    for (int i = 0; i < 40; i++) {
      message(wa, "ASSISTANT", T.plusSeconds(i), null, false, "SENT");
    }
    for (int i = 0; i < 6; i++) {
      message(instagram, "ASSISTANT", T.plusSeconds(i), null, false, "SENT");
    }
    for (int i = 0; i < 200; i++) {
      message(wa, "ASSISTANT", T.plusSeconds(100 + i), "BULK", false, "SENT");
    }

    List<Count> counts = counts(bot, day("2026-12-01"), day("2026-12-01"), GroupBy.CHANNEL,
        EnumSet.of(ActivityKind.ASSISTANT_REPLY, ActivityKind.BULK_SEND));

    assertThat(counts).extracting(Count::kind, Count::channel, Count::count).containsExactlyInAnyOrder(
        tuple(ActivityKind.ASSISTANT_REPLY, ActivityChannel.WHATSAPP, 40L),
        tuple(ActivityKind.ASSISTANT_REPLY, ActivityChannel.INSTAGRAM, 6L),
        tuple(ActivityKind.BULK_SEND, ActivityChannel.WHATSAPP, 200L));
    Long direct = jdbc.queryForObject(
        "SELECT count(*) FROM messages WHERE role = 'ASSISTANT' AND origin IS NULL"
            + " AND conversation_id IN (:ids)", Map.of("ids", List.of(wa, instagram)), Long.class);
    assertThat(direct).isEqualTo(46L);
  }

  @Test
  void aWeekRunsMondayToSundayOnTheBusinessClockAcrossADstChange() {
    // Madrid leaves summer time on Sunday 2026-10-25: Monday 00:00 is UTC+2, Sunday 24:00 UTC+1.
    String wa = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(wa, "ASSISTANT", Instant.parse("2026-10-18T21:59:59Z"), null, false, "SENT"); // before
    message(wa, "ASSISTANT", Instant.parse("2026-10-18T22:00:00Z"), null, false, "SENT"); // Monday
    message(wa, "ASSISTANT", Instant.parse("2026-10-25T22:59:59Z"), null, false, "SENT"); // Sunday
    message(wa, "ASSISTANT", Instant.parse("2026-10-25T23:00:00Z"), null, false, "SENT"); // after

    List<Count> counts = counts(bot, day("2026-10-19"), day("2026-10-25"), GroupBy.DAY,
        EnumSet.of(ActivityKind.ASSISTANT_REPLY));

    assertThat(counts).extracting(Count::day, Count::count)
        .containsExactly(tuple(day("2026-10-19"), 1L), tuple(day("2026-10-25"), 1L));
  }

  @Test
  void unansweredWaitsTenMinutesAndNeverCountsAPausedThread() {
    String silent = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(silent, "USER", NOW.minusSeconds(900), null, false, "SENT");
    message(silent, "USER", NOW.minusSeconds(800), null, false, "SENT");
    message(silent, "ASSISTANT", NOW.minusSeconds(700), "BULK", false, "SENT");
    message(silent, "ASSISTANT", NOW.minusSeconds(600), null, false, "FAILED");
    String answered = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(answered, "USER", NOW.minusSeconds(900), null, false, "SENT");
    message(answered, "ASSISTANT", NOW.minusSeconds(30), null, false, "SENT");
    String fresh = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(fresh, "USER", NOW.minusSeconds(599), null, false, "SENT");
    String paused = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(paused, "USER", NOW.minusSeconds(3600), null, false, "SENT");
    sql("UPDATE conversations SET bot_paused_at = :t WHERE id = :id",
        Map.of("id", paused, "t", at(NOW.minusSeconds(3600))));

    assertThat(activity.unanswered(BotId.of(bot), NOW))
        .extracting(u -> u.conversationId().value(), ActivityRepository.Unanswered::since)
        .containsExactly(tuple(silent, NOW.minusSeconds(900)));
    assertThat(counts(bot, day("2026-12-08"), day("2026-12-08"), GroupBy.CHANNEL,
        EnumSet.of(ActivityKind.UNANSWERED_CUSTOMER)))
        .extracting(Count::count).containsExactly(1L);
  }

  @Test
  void onlyAHandoffOrSupervisorPauseWithNoHumanReplySinceIsLiftable() {
    Instant pausedAt = T.plusSeconds(100);
    String handoff = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(handoff, "USER", pausedAt, "HANDOFF", false, "SENT");
    String supervised = conversation(bot, "WHATSAPP", "CUSTOMER");
    String thread = conversation(bot, "DASHBOARD", "OWNER_ADMIN");
    sql("INSERT INTO owner_action_log (id, conversation_id, tool, summary, status, settled_at,"
        + " actor, target_conversation_id) VALUES (:id, :c, 'pause_conversation', 's',"
        + " 'EXECUTED', :t, 'SUPERVISOR', :x)",
        Map.of("id", next("l"), "c", thread, "t", at(pausedAt), "x", supervised));

    assertThat(liftable(handoff, pausedAt)).isTrue();
    assertThat(liftable(supervised, pausedAt)).isTrue();
    // Paused again later by someone else: the instant no longer matches.
    assertThat(liftable(handoff, pausedAt.plusSeconds(5))).isFalse();
    message(handoff, "OWNER", pausedAt.plusSeconds(60), null, false, "SENT");
    assertThat(liftable(handoff, pausedAt)).isFalse();
  }

  private boolean liftable(String conversationId, Instant pausedAt) {
    return activity.pausedByHandoffOrSupervisor(
        com.expressai.domain.id.ConversationId.of(conversationId), pausedAt);
  }

  @Test
  void anotherAssistantOfTheSameAccountIsInvisible() {
    String other = newBot("b2_" + run);
    message(conversation(bot, "WHATSAPP", "CUSTOMER"), "USER", T, null, false, "SENT");
    String theirs = conversation(other, "WHATSAPP", "CUSTOMER");
    message(theirs, "USER", T, null, false, "SENT");
    message(theirs, "USER", T.plusSeconds(1), null, false, "SENT");

    assertThat(counts(bot, day("2026-12-01"), day("2026-12-01"), GroupBy.CHANNEL,
        EnumSet.of(ActivityKind.CUSTOMER_MESSAGE)))
        .extracting(Count::count).containsExactly(1L);
    assertThat(activity.unanswered(BotId.of(bot), NOW)).hasSize(1);
  }

  @Test
  void aPeriodLongerThan366DaysIsRefused() {
    assertThat(counts(bot, day("2026-01-01"), day("2027-01-01"), GroupBy.CHANNEL, ALL)).isEmpty();
    assertThatThrownBy(
        () -> counts(bot, day("2026-01-01"), day("2027-01-02"), GroupBy.CHANNEL, ALL))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("366 days");
  }

  private List<Count> counts(String botId, LocalDate from, LocalDate to, GroupBy groupBy,
      EnumSet<ActivityKind> kinds) {
    return activity.counts(BotId.of(botId), MADRID, from, to, kinds, groupBy, NOW);
  }

  private static LocalDate day(String iso) {
    return LocalDate.parse(iso);
  }

  private static Timestamp at(Instant instant) {
    return Timestamp.from(instant);
  }

  private void sql(String statement, Map<String, ?> params) {
    jdbc.update(statement, params);
  }

  private String next(String prefix) {
    return prefix + "_" + run + "_" + sequence++;
  }

  private String newBot(String id) {
    sql("INSERT INTO bots (id, user_id, name, personality, status, created_at, updated_at)"
        + " VALUES (:id, :u, 'Luna', 'p', 'DISCONNECTED', :t, :t)",
        Map.of("id", id, "u", owner, "t", at(T)));
    return id;
  }

  private String conversation(String botId, String channel, String kind) {
    String id = next("c");
    sql("INSERT INTO conversations (id, bot_id, whatsapp_jid, channel, kind,"
        + " created_at, updated_at) VALUES (:id, :b, :id, :ch, :k, :t, :t)",
        Map.of("id", id, "b", botId, "ch", channel, "k", kind, "t", at(T)));
    return id;
  }

  private void message(String conversation, String role, Instant createdAt, String origin,
      boolean manual, String delivery) {
    var params = new java.util.HashMap<String, Object>();
    params.put("id", next("m"));
    params.put("c", conversation);
    params.put("r", role);
    params.put("t", at(createdAt));
    params.put("o", origin);
    params.put("manual", manual);
    params.put("d", delivery);
    sql("INSERT INTO messages (id, conversation_id, role, content, created_at, origin,"
        + " manual_reply, delivery_status) VALUES (:id, :c, :r, 'x', :t, :o, :manual, :d)", params);
  }

  private void voiceCall(String conversation, Instant startedAt) {
    sql("INSERT INTO voice_calls (id, external_call_id, bot_id, conversation_id, direction,"
        + " outcome, started_at) VALUES (:id, :id, :b, :c, 'INBOUND', 'COMPLETED', :t)",
        Map.of("id", next("v"), "b", bot, "c", conversation, "t", at(startedAt)));
  }

  private void payment(String conversation, String status, Instant completedAt) {
    sql("INSERT INTO payments (id, bot_id, conversation_id, owner_user_id, stripe_account_id,"
        + " status, created_at, completed_at) VALUES (:id, :b, :c, :u, 'acct', :s, :t, :t)",
        Map.of("id", next("p"), "b", bot, "c", conversation, "u", owner, "s", status,
            "t", at(completedAt)));
  }

  private void supervisorAction(String ownerThread, String target, String actor, Instant at) {
    sql("INSERT INTO owner_action_log (id, conversation_id, tool, summary, status, settled_at,"
        + " actor, target_conversation_id) VALUES (:id, :c, 'pause', 's', 'EXECUTED', :t, :a, :x)",
        Map.of("id", next("l"), "c", ownerThread, "t", at(at), "a", actor, "x", target));
  }

  @Test
  void conversationsToReadNeverCrossesAssistantsOrIncludesOwnerThreads() {
    String mine = conversation(bot, "WHATSAPP", "CUSTOMER");
    message(mine, "USER", T, null, false, "SENT");
    String instagram = conversation(bot, "INSTAGRAM", "CUSTOMER");
    message(instagram, "USER", T.plusSeconds(5), null, false, "SENT");
    String ownerThread = conversation(bot, "DASHBOARD", "OWNER_ADMIN");
    message(ownerThread, "USER", T, null, false, "SENT");
    String theirs = conversation(newBot("b3_" + run), "WHATSAPP", "CUSTOMER");
    message(theirs, "USER", T, null, false, "SENT");

    var all = activity.conversationsToRead(BotId.of(bot), T.minusSeconds(60), NOW, null, false,
        java.util.Set.of(), 40);
    var asked = activity.conversationsToRead(BotId.of(bot), T.minusSeconds(60), NOW, null, false,
        java.util.Set.of(com.expressai.domain.id.ConversationId.of(theirs)), 40);
    var flagged = activity.conversationsToRead(BotId.of(bot), T.minusSeconds(60), NOW, null, true,
        java.util.Set.of(), 40);

    assertThat(all).extracting(t -> t.conversationId().value()).containsExactly(instagram, mine);
    assertThat(asked).isEmpty();
    assertThat(flagged).isEmpty();
  }
}
