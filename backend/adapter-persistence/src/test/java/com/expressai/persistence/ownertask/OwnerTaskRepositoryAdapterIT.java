package com.expressai.persistence.ownertask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.OwnerTaskRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.OwnerTask;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OwnerTaskId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({
    OwnerTaskRepositoryAdapter.class,
    ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class,
    UserRepositoryAdapter.class,
    OwnerTaskRepositoryAdapterIT.Beans.class
})
// @DataJpaTest normally wraps each test in a transaction it rolls back afterwards. That would
// hide the seeded bot/conversation rows from OwnerTaskRepositoryAdapter#save's own
// REQUIRES_NEW transaction (a suspended, uncommitted outer transaction is invisible to a nested
// one), defeating the exact behaviour under test — so this class opts out and lets everything
// commit for real, like production (see VoiceCallRepositoryAdapterIT, same pattern). Rows are
// left in the shared Testcontainers instance, which is fine: every id here is nanoTime-suffixed.
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OwnerTaskRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-09-09T10:00:00Z");

  @TestConfiguration
  static class Beans {
    @Bean Clock clock() { return () -> T0; }
  }

  @Autowired OwnerTaskRepository tasks;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;
  private ConversationId convId;
  private String taskPrefix;

  @BeforeEach
  void seed() {
    // Mirror VoiceCallRepositoryAdapterIT/PendingOwnerActionRepositoryAdapterIT's seed: a user,
    // a bot, an OWNER_ADMIN conversation, every id nanoTime-suffixed since rows here commit for
    // real and are never cleaned up between test methods or runs.
    UserId userId = UserId.of("u_task_" + System.nanoTime());
    users.save(User.newSignup(userId, Email.of(userId.value() + "@example.com"), T0));
    botId = BotId.of("b_task_" + System.nanoTime());
    bots.save(Bot.create(botId, userId, "Ana", "p", T0));
    convId = ConversationId.of("c_task_" + System.nanoTime());
    Conversation c =
        Conversation.start(convId, botId, WhatsappJid.of("34600111222@s.whatsapp.net"), T0);
    c.markOwnerAdmin();
    conversations.save(c);
    taskPrefix = "t_" + System.nanoTime() + "_";
  }

  private OwnerTask queued(String suffix, Instant at) {
    return OwnerTask.queue(
        OwnerTaskId.of(taskPrefix + suffix), botId, convId, "goal " + suffix, at);
  }

  /** This test class's own ids out of a platform-wide query's result. */
  private List<String> mine(List<OwnerTask> found) {
    return found.stream().map(t -> t.id().value()).filter(id -> id.startsWith(taskPrefix))
        .toList();
  }

  @Test
  void saveRoundTripsEveryField() {
    OwnerTask t = queued("1", T0);
    t.start(T0.plusSeconds(1));
    t.noteProgress("half way", T0.plusSeconds(2));
    t.roundDone(T0.plusSeconds(3));
    t.complete("the report", T0.plusSeconds(4));
    tasks.save(t);

    OwnerTask back = tasks.findById(OwnerTaskId.of(taskPrefix + "1")).orElseThrow();
    assertThat(back.goal()).isEqualTo("goal 1");
    assertThat(back.status()).isEqualTo(OwnerTask.Status.DONE);
    assertThat(back.progress()).contains("half way");
    assertThat(back.rounds()).isEqualTo(1);
    assertThat(back.report()).contains("the report");
    assertThat(back.startedAt()).contains(T0.plusSeconds(1));
    assertThat(back.finishedAt()).contains(T0.plusSeconds(4));
    assertThat(back.updatedAt()).isEqualTo(T0.plusSeconds(4));
    assertThat(back.deliveredAt()).isEmpty();
  }

  @Test
  void onlyOneActiveTaskPerThread() {
    tasks.save(queued("1", T0));
    assertThatThrownBy(() -> tasks.save(queued("2", T0.plusSeconds(1))))
        .isInstanceOf(DataIntegrityViolationException.class);
    OwnerTask first = tasks.findActiveByConversation(convId).orElseThrow();
    first.cancel(T0.plusSeconds(2));
    tasks.save(first);
    tasks.save(queued("3", T0.plusSeconds(3)));
    assertThat(tasks.findActiveByConversation(convId).orElseThrow().id().value())
        .isEqualTo(taskPrefix + "3");
  }

  @Test
  void claimIsExclusive() {
    tasks.save(queued("1", T0));
    assertThat(tasks.claimForRun(OwnerTaskId.of(taskPrefix + "1"), T0.plusSeconds(5))).isTrue();
    assertThat(tasks.claimForRun(OwnerTaskId.of(taskPrefix + "1"), T0.plusSeconds(6))).isFalse();
    OwnerTask t = tasks.findById(OwnerTaskId.of(taskPrefix + "1")).orElseThrow();
    assertThat(t.status()).isEqualTo(OwnerTask.Status.RUNNING);
    assertThat(t.startedAt()).contains(T0.plusSeconds(5));
    assertThat(t.updatedAt()).isEqualTo(T0.plusSeconds(5));
  }

  @Test
  void deliveryClaimIsExclusiveAndRefusesARunningRow() {
    // Addressed by id only, so the rows this class leaves behind in the shared container cannot
    // interfere; the ids are nanoTime-prefixed like every other row here.
    OwnerTask running = queued("run", T0);
    tasks.save(running);
    assertThat(tasks.claimForRun(OwnerTaskId.of(taskPrefix + "run"), T0)).isTrue();
    assertThat(tasks.claimForDelivery(OwnerTaskId.of(taskPrefix + "run"), T0.plusSeconds(1)))
        .as("a RUNNING row has no report to deliver")
        .isFalse();

    OwnerTask done = tasks.findById(OwnerTaskId.of(taskPrefix + "run")).orElseThrow();
    done.complete("the report", T0.plusSeconds(2));
    tasks.save(done);
    assertThat(tasks.claimForDelivery(OwnerTaskId.of(taskPrefix + "run"), T0.plusSeconds(3)))
        .isTrue();
    assertThat(tasks.claimForDelivery(OwnerTaskId.of(taskPrefix + "run"), T0.plusSeconds(4)))
        .as("the second thread must lose")
        .isFalse();
    OwnerTask claimed = tasks.findById(OwnerTaskId.of(taskPrefix + "run")).orElseThrow();
    assertThat(claimed.deliveredAt()).contains(T0.plusSeconds(3));
    assertThat(claimed.updatedAt()).isEqualTo(T0.plusSeconds(3));
    assertThat(tasks.findUndeliveredByConversation(convId)).isEmpty();

    // A failed send releases the claim and the report is offered again.
    claimed.releaseDelivery();
    tasks.save(claimed);
    assertThat(tasks.findUndeliveredByConversation(convId)).extracting(t -> t.id().value())
        .containsExactly(taskPrefix + "run");
    assertThat(tasks.claimForDelivery(OwnerTaskId.of(taskPrefix + "run"), T0.plusSeconds(5)))
        .isTrue();
  }

  @Test
  void queuedStaleAndUndeliveredQueries() {
    OwnerTask old = queued("old", T0.minusSeconds(120));
    tasks.save(old);
    // findQueuedBefore / findRunningStaleBefore are platform-wide and the container is shared
    // with every other IT in the run, so only this test's own rows (taskPrefix) are asserted on
    // — a sibling test's leftover row must not turn these into flakes. The limit is 10 and
    // ordering is by the cutoff column, so a full page of foreign rows could hide ours; that is
    // the same risk every other query here runs and is why each IT prefixes its ids.
    assertThat(mine(tasks.findQueuedBefore(T0.minusSeconds(60), 10)))
        .containsExactly(taskPrefix + "old");
    assertThat(mine(tasks.findQueuedBefore(T0.minusSeconds(600), 10))).isEmpty();

    old.start(T0.minusSeconds(100));
    tasks.save(old);
    assertThat(mine(tasks.findRunningStaleBefore(T0.minusSeconds(50), 10)))
        .containsExactly(taskPrefix + "old");
    assertThat(mine(tasks.findRunningStaleBefore(T0.minusSeconds(200), 10))).isEmpty();

    old.fail("lost", T0);
    tasks.save(old);
    assertThat(tasks.findUndeliveredByConversation(convId)).extracting(t -> t.id().value())
        .containsExactly(taskPrefix + "old");
    old.markDelivered(T0.plusSeconds(1));
    tasks.save(old);
    assertThat(tasks.findUndeliveredByConversation(convId)).isEmpty();
    assertThat(tasks.findRecentByConversation(convId, 3)).hasSize(1);
  }

  @Autowired org.springframework.transaction.PlatformTransactionManager transactions;

  @Test void cancellationRollsBackWithUnlinkAndDefeatsStaleWorker() {
    var task = queued("race", T0);
    tasks.save(task);
    tasks.claimForRun(task.id(), T0);
    var stale = tasks.findById(task.id()).orElseThrow();
    new org.springframework.transaction.support.TransactionTemplate(transactions)
        .executeWithoutResult(tx -> {
          assertThat(tasks.cancelActive(task.id(), T0.plusSeconds(1))).isTrue();
          tx.setRollbackOnly();
        });
    assertThat(tasks.findById(task.id()).orElseThrow().status()).isEqualTo(OwnerTask.Status.RUNNING);
    assertThat(tasks.cancelActive(task.id(), T0.plusSeconds(2))).isTrue();
    stale.roundDone(T0.plusSeconds(3));
    assertThat(tasks.updateRunning(stale)).isFalse();
    stale.complete("report", T0.plusSeconds(4));
    assertThat(tasks.updateRunning(stale)).isFalse();
    assertThat(tasks.findById(task.id()).orElseThrow().status()).isEqualTo(OwnerTask.Status.CANCELLED);
  }

  @Test void releasedReportRetainsCommittedChunkProgress() {
    var task = queued("progress", T0);
    tasks.save(task);
    assertThat(tasks.claimForRun(task.id(), T0)).isTrue();
    var worker = tasks.findById(task.id()).orElseThrow();
    worker.complete("chunk one and chunk two", T0.plusSeconds(1));
    assertThat(tasks.updateRunning(worker)).isTrue();
    var claimed = T0.plusSeconds(2);
    assertThat(tasks.claimForDelivery(task.id(), claimed)).isTrue();
    tasks.advanceReport(task.id(), 9);
    tasks.releaseDelivery(task.id(), claimed);
    assertThat(tasks.claimForDelivery(task.id(), T0.plusSeconds(3))).isTrue();
    assertThat(tasks.reportOffset(task.id())).isEqualTo(9);
  }
}
