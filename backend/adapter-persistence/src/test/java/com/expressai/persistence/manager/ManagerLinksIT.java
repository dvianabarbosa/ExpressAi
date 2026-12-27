package com.expressai.persistence.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.ManagerLinks;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JdbcManagerLinks.class)
class ManagerLinksIT extends AbstractPostgresIntegrationTest {
  @Autowired JdbcTemplate db;
  @Autowired ManagerLinks links;
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private final UserId user = UserId.of("a");

  @BeforeEach void seed() {
    for (String id : new String[]{"a", "b"}) {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
          id, id + "@example.test");
      db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
          + " VALUES (?,?,'Bot','p',now(),now())", id, id);
    }
  }

  private void stage(UserId id, String token) {
    String hash = id.value().repeat(64);
    links.mint(id, hash, NOW.plusSeconds(600));
    assertThat(links.stage(hash, "34555", token, NOW, ignored -> {})).isTrue();
    assertThat(links.stage(hash, "34556", token, NOW, ignored -> {})).isFalse();
  }

  @Test void singleUseAndUniquePhone() {
    String token = "1".repeat(64);
    stage(user, token);
    assertThat(links.byPhone("34555")).isEmpty();
    assertThat(links.pending(token, NOW.plusSeconds(900))).isEmpty();
    stage(UserId.of("b"), "2".repeat(64));
    assertThat(links.confirm(token, NOW, (pending, old) -> {})).isTrue();
    assertThat(links.confirm(token, NOW, (pending, old) -> {})).isFalse();
    assertThat(links.confirm("2".repeat(64), NOW, (pending, old) -> {})).isFalse();
    assertThat(links.byPhone("34555").orElseThrow().userId()).isEqualTo(user);
  }

  @Test void targetedWritesSingleClaimOwnershipAndCascades() {
    String token = "1".repeat(64);
    stage(user, token);
    links.confirm(token, NOW, (pending, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.touch(link, NOW.plusSeconds(50));
    links.hold(link, "hello", NOW);
    assertThat(links.choose(link, BotId.of("b"), NOW)).isEmpty();
    assertThat(links.choose(link, BotId.of("a"), NOW).orElseThrow().text()).isEqualTo("hello");
    assertThat(links.choose(link, BotId.of("a"), NOW).orElseThrow().text()).isNull();
    links.touch(link, NOW.plusSeconds(10));
    assertThat(links.byUser(user).orElseThrow().active()).isEqualTo(BotId.of("a"));
    assertThat(links.byUser(user).orElseThrow().inbound()).isEqualTo(NOW.plusSeconds(50));
    db.update("DELETE FROM bots WHERE id='a'");
    assertThat(links.byUser(user).orElseThrow().active()).isNull();
    db.update("DELETE FROM users WHERE id='a'");
    assertThat(links.byUser(user)).isEmpty();
  }

  @Test void expiredCodesAndHeldQuestionsAreNeverConsumedAndStaleUnlinkIsIgnored() {
    String hash = "a".repeat(64);
    String token = "1".repeat(64);
    links.mint(user, hash, NOW);
    assertThat(links.stage(hash, "34555", token, NOW, ignored -> {})).isFalse();
    stage(user, token);
    links.confirm(token, NOW, (p, old) -> {});
    var link = links.byUser(user).orElseThrow();
    links.hold(link, "old", NOW);
    assertThat(links.choose(link, BotId.of("a"), NOW.plusSeconds(600))
        .orElseThrow().text()).isNull();
    var stale = new ManagerLinks.Link(user, "34666", NOW, NOW, null);
    assertThat(links.unlink(user, stale, ignored -> {})).isEmpty();
    assertThat(links.byPhone("34555")).isPresent();
    assertThat(links.unlink(user, link, ignored -> {})).isPresent();
    assertThat(links.unlink(user, null, ignored -> {})).isEmpty();
  }

  /** Separate committed transactions are essential here. A test transaction would hide the
   * seed rows from both connections and never exercise a contended update. */
  @Test
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  void twoSessionsCanClaimEachSecretAndQuestionOnlyOnce() throws Exception {
    try {
      String hash = "3".repeat(64);
      String token = "4".repeat(64);
      links.mint(user, hash, NOW.plusSeconds(600));
      assertThatThrownBy(() -> links.stage(hash, "34555", token, NOW, ignored -> {
        throw new IllegalStateException("mail failed");
      })).isInstanceOf(IllegalStateException.class);
      assertThat(links.pending(token, NOW)).isEmpty();
      race(() -> links.stage(hash, "34555", token, NOW, ignored -> {}),
          () -> links.stage(hash, "34555", token, NOW, ignored -> {}));
      race(() -> links.confirm(token, NOW, (p, old) -> {}),
          () -> links.confirm(token, NOW, (p, old) -> {}));
      var link = links.byUser(user).orElseThrow();
      links.hold(link, "held", NOW);
      race(() -> links.choose(link, BotId.of("a"), NOW).orElseThrow().text() != null,
          () -> links.choose(link, BotId.of("a"), NOW).orElseThrow().text() != null);
      links.unlink(user, link, ignored -> {});
      stage(user, token);
      stage(UserId.of("b"), "5".repeat(64));
      race(() -> links.confirm(token, NOW, (p, old) -> {}),
          () -> links.confirm("5".repeat(64), NOW, (p, old) -> {}));
    } finally {
      db.update("DELETE FROM bots WHERE id IN ('a','b')");
      db.update("DELETE FROM users WHERE id IN ('a','b')");
    }
  }

  private void race(java.util.concurrent.Callable<Boolean> first,
      java.util.concurrent.Callable<Boolean> second) throws Exception {
    var start = new java.util.concurrent.CyclicBarrier(2);
    var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var one = pool.submit(() -> {
        start.await();
        return first.call();
      });
      var two = pool.submit(() -> {
        start.await();
        return second.call();
      });
      assertThat(one.get(15, java.util.concurrent.TimeUnit.SECONDS))
          .isNotEqualTo(two.get(15, java.util.concurrent.TimeUnit.SECONDS));
    } finally {
      pool.shutdownNow();
    }
  }
}
