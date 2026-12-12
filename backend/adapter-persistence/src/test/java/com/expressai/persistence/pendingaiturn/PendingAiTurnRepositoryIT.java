package com.expressai.persistence.pendingaiturn;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.ConversationRepository;
import com.expressai.application.port.out.PendingAiTurnRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Conversation;
import com.expressai.domain.entity.PendingAiTurn;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.domain.valuetype.WhatsappJid;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.conversation.ConversationRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({PendingAiTurnRepositoryAdapter.class, ConversationRepositoryAdapter.class,
    BotRepositoryAdapter.class, UserRepositoryAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PendingAiTurnRepositoryIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-08-22T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final Duration IDLE = Duration.ofSeconds(3);
  private static final Duration MAX = Duration.ofSeconds(12);
  private static final Duration RECLAIM = Duration.ofMinutes(2);

  @Autowired PendingAiTurnRepository pending;
  @Autowired ConversationRepository conversations;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;
  @Autowired JpaPendingAiTurnRepository jpa;

  private ConversationId conversationId;
  private BotId botId;

  @BeforeEach
  void seed() {
    // claimDue() sweeps the whole table by fire_at, not just this test's conversation, and this
    // class runs outside a transaction (NOT_SUPPORTED) so nothing rolls back between tests. Every
    // test shares T0, so a prior test's un-claimed or un-completed row would otherwise leak into
    // this test's claimDue() window.
    jpa.deleteAll();
    UserId ownerId = UserId.of("u_pend_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_pend_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    conversationId = ConversationId.of("c_pend_" + System.nanoTime());
    conversations.save(Conversation.start(
        conversationId, botId, WhatsappJid.of("34600000094@s.whatsapp.net"), T0));
  }

  @Test
  void secondMessageSlidesFireAtAndBumpsRevision() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    pending.enqueue(conversationId, botId, T0.plusSeconds(1), IDLE, MAX);

    PendingAiTurnJpaEntity row = jpa.findById(conversationId.value()).orElseThrow();
    assertThat(row.getFirstSeenAt()).isEqualTo(T0);
    assertThat(row.getFireAt()).isEqualTo(T0.plusSeconds(4));
    assertThat(row.getRevision()).isEqualTo(2L);
  }

  @Test
  void fireAtIsPinnedToTheCap() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    pending.enqueue(conversationId, botId, T0.plusSeconds(11), IDLE, MAX);

    // now + idle would be T0+14, past the cap, so the cap wins.
    assertThat(jpa.findById(conversationId.value()).orElseThrow().getFireAt())
        .isEqualTo(T0.plusSeconds(12));
  }

  @Test
  void aRowNotYetDueIsWithheldFromClaimDue() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);

    // fire_at is T0+3 (IDLE); T0+2 hasn't arrived yet, so the row must not be claimable.
    assertThat(pending.claimDue(T0.plusSeconds(2), RECLAIM, 50)).isEmpty();
  }

  @Test
  void enqueueClearsAnExistingClaimSoTheRowIsImmediatelyReclaimable() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    assertThat(pending.claimDue(T0.plusSeconds(4), RECLAIM, 50)).hasSize(1);
    // Claimed — a second claim must not see it.
    assertThat(pending.claimDue(T0.plusSeconds(5), RECLAIM, 50)).isEmpty();

    pending.enqueue(conversationId, botId, T0.plusSeconds(5), IDLE, MAX);

    // Re-armed: available again at its new fire_at, without waiting out RECLAIM.
    assertThat(pending.claimDue(T0.plusSeconds(9), RECLAIM, 50)).hasSize(1);
  }

  @Test
  void completeDeletesTheClaimedRevisionButSparesARearmedRow() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    PendingAiTurn claimed = pending.claimDue(T0.plusSeconds(4), RECLAIM, 50).get(0);

    pending.enqueue(conversationId, botId, T0.plusSeconds(5), IDLE, MAX);
    pending.completeIfUnchanged(claimed.conversationId(), claimed.revision());

    assertThat(jpa.findById(conversationId.value())).isPresent();
  }

  @Test
  void completeDeletesTheRowWhenNothingArrivedMidTurn() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    PendingAiTurn claimed = pending.claimDue(T0.plusSeconds(4), RECLAIM, 50).get(0);

    pending.completeIfUnchanged(claimed.conversationId(), claimed.revision());

    assertThat(jpa.findById(conversationId.value())).isEmpty();
  }

  /** The case a fire_at comparison would get wrong: at the cap, a further enqueue recomputes the
   *  identical fire_at, so only the revision counter distinguishes the two states. */
  @Test
  void aRearmAtTheCapStillSparesTheRow() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    pending.enqueue(conversationId, botId, T0.plusSeconds(11), IDLE, MAX);
    PendingAiTurn claimed = pending.claimDue(T0.plusSeconds(12), RECLAIM, 50).get(0);

    // fire_at is already pinned to T0+12; this enqueue recomputes exactly T0+12 again.
    pending.enqueue(conversationId, botId, T0.plusSeconds(11).plusMillis(500), IDLE, MAX);
    pending.completeIfUnchanged(claimed.conversationId(), claimed.revision());

    assertThat(jpa.findById(conversationId.value())).isPresent();
  }

  @Test
  void aStaleClaimIsHandedOutAgain() {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    pending.claimDue(T0.plusSeconds(4), RECLAIM, 50);

    assertThat(pending.claimDue(T0.plusSeconds(4).plus(RECLAIM).plusSeconds(1), RECLAIM, 50))
        .hasSize(1);
  }

  @Test
  void concurrentClaimsHandTheRowToExactlyOneCaller() throws Exception {
    pending.enqueue(conversationId, botId, T0, IDLE, MAX);
    int threads = 8;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CyclicBarrier startLine = new CyclicBarrier(threads);
    try {
      Callable<Integer> claim = () -> {
        startLine.await(5, TimeUnit.SECONDS);
        return pending.claimDue(T0.plusSeconds(4), RECLAIM, 50).size();
      };
      int claimed = 0;
      for (Future<Integer> f : pool.invokeAll(Collections.nCopies(threads, claim))) {
        claimed += f.get(10, TimeUnit.SECONDS);
      }
      assertThat(claimed).isEqualTo(1);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void concurrentEnqueuesLeaveExactlyOneRow() throws Exception {
    int threads = 8;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CyclicBarrier startLine = new CyclicBarrier(threads);
    try {
      Callable<Void> enqueue = () -> {
        startLine.await(5, TimeUnit.SECONDS);
        pending.enqueue(conversationId, botId, T0, IDLE, MAX);
        return null;
      };
      for (Future<Void> f : pool.invokeAll(Collections.nCopies(threads, enqueue))) {
        f.get(10, TimeUnit.SECONDS);
      }
      List<PendingAiTurnJpaEntity> all = jpa.findAll();
      assertThat(all).hasSize(1);
      assertThat(all.get(0).getRevision()).isEqualTo((long) threads);
    } finally {
      pool.shutdownNow();
    }
  }
}
