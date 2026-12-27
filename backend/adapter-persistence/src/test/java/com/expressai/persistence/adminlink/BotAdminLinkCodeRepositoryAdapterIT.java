package com.expressai.persistence.adminlink;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotAdminLinkCodeRepository;
import com.expressai.application.port.out.BotAdminLinkCodeRepository.PendingConfirmation;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

/** The per-bot admin-link handshake row (V100): one live code per BOT; a pending email
 *  confirmation staged on it, found only by unexpired token hash, replaced by re-staging, and
 *  wiped by a fresh code mint ({@code put}). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({BotAdminLinkCodeRepositoryAdapter.class, BotRepositoryAdapter.class,
    UserRepositoryAdapter.class})
class BotAdminLinkCodeRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-08-31T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired BotAdminLinkCodeRepository repo;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seed() {
    UserId ownerId = UserId.of("u_balc_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_balc_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
    repo.put(botId, "123456", T0.plusSeconds(600));
  }

  @Test
  void activeCodeMatchesOnlyItsOwnBotUntilExpiry() {
    assertThat(repo.isActiveCode(botId, "123456", T0)).isTrue();
    assertThat(repo.isActiveCode(botId, "000000", T0)).isFalse();
    assertThat(repo.isActiveCode(botId, "123456", T0.plusSeconds(601))).isFalse();
  }

  @Test
  void twoBotsMayHoldTheSameLiveCode() {
    BotId other = BotId.of("b_balc_other_" + System.nanoTime());
    bots.save(Bot.create(other, bots.findById(botId).orElseThrow().ownerId(), "Other",
        "personality", T0));
    repo.put(other, "123456", T0.plusSeconds(600));

    assertThat(repo.isActiveCode(botId, "123456", T0)).isTrue();
    assertThat(repo.isActiveCode(other, "123456", T0)).isTrue();
  }

  @Test
  void consumingTheCodeKeepsThePendingConfirmation() {
    repo.putPending(botId, "34670111222", "hash-k", T0.plusSeconds(900));

    repo.consumeCode(botId, T0.plusSeconds(5));

    assertThat(repo.isActiveCode(botId, "123456", T0.plusSeconds(6))).isFalse();
    assertThat(repo.findPendingByTokenHash("hash-k", T0.plusSeconds(6)))
        .hasValueSatisfying(p -> assertThat(p.phoneDigits()).isEqualTo("34670111222"));
  }

  @Test
  void stagedPendingIsFoundByUnexpiredTokenHash() {
    repo.putPending(botId, "34670111222", "hash-a", T0.plusSeconds(900));

    Optional<PendingConfirmation> found = repo.findPendingByTokenHash("hash-a", T0);

    assertThat(found).isPresent();
    assertThat(found.get().botId()).isEqualTo(botId);
    assertThat(found.get().phoneDigits()).isEqualTo("34670111222");
    assertThat(repo.findPendingByTokenHash("hash-a", T0.plusSeconds(901))).isEmpty();
  }

  @Test
  void restagingReplacesThePreviousPending() {
    repo.putPending(botId, "34670111222", "hash-old", T0.plusSeconds(900));
    repo.putPending(botId, "34670333444", "hash-new", T0.plusSeconds(900));

    assertThat(repo.findPendingByTokenHash("hash-old", T0)).isEmpty();
    assertThat(repo.findPendingByTokenHash("hash-new", T0))
        .hasValueSatisfying(p -> assertThat(p.phoneDigits()).isEqualTo("34670333444"));
  }

  @Test
  void mintingANewCodeClearsThePending() {
    repo.putPending(botId, "34670111222", "hash-c", T0.plusSeconds(900));

    repo.put(botId, "654321", T0.plusSeconds(600));

    assertThat(repo.findPendingByTokenHash("hash-c", T0)).isEmpty();
    assertThat(repo.isActiveCode(botId, "654321", T0)).isTrue();
  }

  @Test
  void deleteRemovesCodeAndPendingTogether() {
    repo.putPending(botId, "34670111222", "hash-d", T0.plusSeconds(900));

    repo.delete(botId);

    assertThat(repo.findPendingByTokenHash("hash-d", T0)).isEmpty();
    assertThat(repo.isActiveCode(botId, "123456", T0)).isFalse();
  }

  @Test void staleConfirmationCannotConsumeReplacement() {
    repo.putPending(botId, "34670111222", "old", T0.plusSeconds(600));
    var pending = repo.findPendingByTokenHash("old", T0).orElseThrow();
    repo.put(botId, "654321", T0.plusSeconds(600));
    repo.putPending(botId, "34670111222", "new", T0.plusSeconds(600));
    assertThat(repo.consumePending(pending, "old", T0)).isFalse();
    assertThat(repo.consumePending(pending, "new", T0)).isTrue();
    assertThat(repo.consumePending(pending, "new", T0)).isFalse();
  }
}
