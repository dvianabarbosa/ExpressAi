package com.expressai.persistence.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.IdempotencyStore;
import com.expressai.application.port.out.IdempotencyStore.Claim;
import com.expressai.application.port.out.IdempotencyStore.Outcome;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The claim is the atomic arbiter of "send exactly once": it must hold across real, separately
 *  committed connections, so the whole class runs outside the test transaction. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({IdempotencyStoreAdapter.class, BotRepositoryAdapter.class, UserRepositoryAdapter.class})
class IdempotencyStoreAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 = Instant.parse("2026-10-20T08:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired IdempotencyStore store;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired JdbcTemplate jdbc;

  private UserId ownerId;
  private BotId botId;

  @BeforeEach
  void seedBot() {
    ownerId = UserId.of("u_idem_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_idem_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("DELETE FROM bots WHERE id = ?", botId.value()); // cascades the keys
    jdbc.update("DELETE FROM users WHERE id = ?", ownerId.value());
  }

  @Test
  void firstClaimWinsAndASecondSeesItInProgress() {
    assertThat(store.claim(botId, "k", "fp", T0).outcome()).isEqualTo(Outcome.CLAIMED);
    assertThat(store.claim(botId, "k", "fp", T0).outcome()).isEqualTo(Outcome.IN_PROGRESS);
  }

  @Test
  void aCompletedKeyReplaysTheStoredResponse() {
    store.claim(botId, "k", "fp", T0);
    store.complete(botId, "k", "wamid.ONE");

    Claim replay = store.claim(botId, "k", "fp", T0.plusSeconds(60));
    assertThat(replay.outcome()).isEqualTo(Outcome.REPLAY);
    assertThat(replay.responseId()).isEqualTo("wamid.ONE");
  }

  @Test
  void aDifferentFingerprintOnTheSameKeyIsAMismatchBothBeforeAndAfterCompletion() {
    store.claim(botId, "k", "fp", T0);
    assertThat(store.claim(botId, "k", "other", T0).outcome()).isEqualTo(Outcome.MISMATCH);
    store.complete(botId, "k", "wamid.ONE");
    assertThat(store.claim(botId, "k", "other", T0).outcome()).isEqualTo(Outcome.MISMATCH);
  }

  @Test
  void keysAreScopedPerBot() {
    UserId otherOwner = UserId.of("u_idem2_" + System.nanoTime());
    users.save(User.newSignup(otherOwner, Email.of(otherOwner.value() + "@example.com"), T0));
    BotId other = BotId.of("b_idem2_" + System.nanoTime());
    bots.save(Bot.create(other, otherOwner, "Other", "p", T0));
    try {
      store.claim(botId, "k", "fp", T0);
      assertThat(store.claim(other, "k", "fp", T0).outcome()).isEqualTo(Outcome.CLAIMED);
    } finally {
      jdbc.update("DELETE FROM bots WHERE id = ?", other.value());
      jdbc.update("DELETE FROM users WHERE id = ?", otherOwner.value());
    }
  }

  @Test
  void releaseFreesAnUnfinishedClaimButNeverACompletedOne() {
    store.claim(botId, "a", "fp", T0);
    store.release(botId, "a");
    assertThat(store.claim(botId, "a", "fp", T0).outcome()).isEqualTo(Outcome.CLAIMED);

    store.complete(botId, "a", "wamid.DONE");
    store.release(botId, "a");
    assertThat(store.claim(botId, "a", "fp", T0).outcome()).isEqualTo(Outcome.REPLAY);
  }

  @Test
  void anAbandonedClaimIsReclaimableAfterTheStaleWindow() {
    store.claim(botId, "k", "fp", T0);
    assertThat(store.claim(botId, "k", "fp", T0.plus(Duration.ofMinutes(4))).outcome())
        .isEqualTo(Outcome.IN_PROGRESS);
    assertThat(store.claim(botId, "k", "fp", T0.plus(Duration.ofMinutes(6))).outcome())
        .isEqualTo(Outcome.CLAIMED);
  }

  @Test
  void aCompletedKeyExpiresAfter24Hours() {
    store.claim(botId, "k", "fp", T0);
    store.complete(botId, "k", "wamid.OLD");
    assertThat(store.claim(botId, "k", "fp", T0.plus(Duration.ofHours(23))).outcome())
        .isEqualTo(Outcome.REPLAY);
    assertThat(store.claim(botId, "k", "fp", T0.plus(Duration.ofHours(25))).outcome())
        .isEqualTo(Outcome.CLAIMED);
  }

  @Test
  void manyConcurrentClaimsOfOneKeyYieldExactlyOneWinner() throws Exception {
    int threads = 24;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Outcome>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      futures.add(pool.submit(() -> {
        go.await();
        return store.claim(botId, "race", "fp", T0).outcome();
      }));
    }
    go.countDown();
    int claimed = 0;
    int inProgress = 0;
    for (Future<Outcome> future : futures) {
      Outcome outcome = future.get();
      if (outcome == Outcome.CLAIMED) claimed++;
      if (outcome == Outcome.IN_PROGRESS) inProgress++;
    }
    pool.shutdown();
    assertThat(claimed).isEqualTo(1);
    assertThat(inProgress).isEqualTo(threads - 1);
  }
}
