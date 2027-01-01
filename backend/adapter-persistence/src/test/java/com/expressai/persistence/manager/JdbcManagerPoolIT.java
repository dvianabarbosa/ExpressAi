package com.expressai.persistence.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.ManagerLinks;
import com.expressai.application.port.out.ManagerPool;
import com.expressai.application.port.out.ManagerPool.Line;
import com.expressai.application.service.support.LinkTokens;
import com.expressai.domain.exception.AssistantConflictException;
import com.expressai.domain.id.UserId;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Committed work: races are what the pool has to settle. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JdbcManagerPool.class, JdbcManagerLinks.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JdbcManagerPoolIT extends AbstractPostgresIntegrationTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final UserId A = UserId.of("pool-a");
  private static final UserId B = UserId.of("pool-b");
  private static final UserId C = UserId.of("pool-c");
  @Autowired JdbcTemplate db;
  @Autowired ManagerPool pool;
  @Autowired ManagerLinks links;
  @Autowired org.springframework.transaction.PlatformTransactionManager transactions;

  @BeforeEach void seed() {
    clean();
    for (UserId id : List.of(A, B, C)) {
      db.update("INSERT INTO users (id,email,created_at,updated_at) VALUES (?,?,now(),now())",
          id.value(), id.value() + "@example.test");
      db.update("INSERT INTO bots (id,user_id,name,personality,created_at,updated_at)"
          + " VALUES (?,?,'Bot','p',now(),now())", id.value(), id.value());
    }
  }

  @AfterEach void clean() {
    db.update("DELETE FROM users WHERE id LIKE 'pool-%'");
    db.update("DELETE FROM manager_routes WHERE phone_id LIKE 'pn%'");
    db.update("DELETE FROM manager_link_intervals WHERE phone_id LIKE 'pn%'");
    db.update("DELETE FROM manager_additions");
    db.update("DELETE FROM manager_numbers WHERE phone_id LIKE 'pn%'");
  }

  private void add(String phoneId, String digits, int capacity, UserId user) {
    var line = new Line(phoneId, digits, "waba");
    pool.reserve(line);
    pool.publish(line, capacity, user);
  }

  private String number(UserId user) {
    return pool.assigned(user).map(Line::phoneId).orElse(null);
  }

  private void link(String phoneId, UserId user, String phone) {
    var on = links.on(phoneId);
    String code = LinkTokens.sha256Hex(phoneId + user.value());
    String token = LinkTokens.sha256Hex(phone + user.value());
    on.mint(user, code, NOW.plusSeconds(600));
    assertThat(on.stage(code, phone, token, NOW, NOW, ignored -> {})).isTrue();
    assertThat(on.confirm(token, NOW, (pending, old) -> {})).isTrue();
  }

  /** How many of the two succeeded when started together. */
  private static int race(Callable<?> first, Callable<?> second) throws Exception {
    var barrier = new CyclicBarrier(2);
    int won = 0;
    try (var threads = Executors.newFixedThreadPool(2)) {
      var results = new ArrayList<java.util.concurrent.Future<?>>();
      for (Callable<?> work : List.of(first, second)) {
        results.add(threads.submit(() -> {
          barrier.await();
          return work.call();
        }));
      }
      for (var result : results) {
        try {
          result.get(20, java.util.concurrent.TimeUnit.SECONDS);
          won++;
        } catch (java.util.concurrent.ExecutionException refused) {
          assertThat(refused.getCause())
              .isInstanceOfAny(AssistantConflictException.class, DataAccessException.class);
        }
      }
    }
    return won;
  }

  @Test void freeNumberGoesToTheFirstAndTheOthersWaitInOrder() {
    add("pn1", "34911", 1, null);
    assertThat(pool.request(A)).isFalse();
    assertThat(number(A)).isEqualTo("pn1");
    assertThat(pool.request(C)).as("one notice").isTrue();
    assertThat(pool.request(C)).isFalse();
    assertThat(pool.request(B)).isTrue();
    add("pn2", "34912", 1, null);
    assertThat(number(C)).isEqualTo("pn2");
    assertThat(number(B)).isNull();
    assertThat(pool.accounts().stream().filter(a -> a.waiting()).map(a -> a.userId()))
        .containsExactly(B.value());
    pool.capacity("pn2", 2);
    assertThat(number(B)).isEqualTo("pn2");
    assertThatThrownBy(() -> pool.capacity("pn2", 1)).isInstanceOf(AssistantConflictException.class);
    assertThat(number(A)).isEqualTo("pn1");
  }

  @Test void aNumberAddedForAnAccountSkipsTheWaitingOnes() {
    pool.request(A);
    add("pn1", "34911", 1, B);
    assertThat(number(B)).isEqualTo("pn1");
    assertThat(number(A)).isNull();
    assertThatThrownBy(() -> pool.assign(A, "pn1")).isInstanceOf(AssistantConflictException.class);
  }

  @Test void aRefusedAccountLeavesNothingAdded() {
    add("pn1", "34911", 1, A);
    var line = new Line("pn2", "34912", "waba");
    pool.reserve(line);
    assertThatThrownBy(() -> pool.publish(line, 1, A)).isInstanceOf(AssistantConflictException.class);
    pool.cancel("pn2");
    assertThat(pool.reserved("pn2")).isFalse();
    assertThat(number(A)).isEqualTo("pn1");
  }

  @Test void twoAccountsAskingTogetherShareOneFreeNumberNever() throws Exception {
    for (int i = 0; i < 8; i++) {
      add("pn" + i, "3491" + i, 1, null);
      race(() -> pool.request(A), () -> pool.request(B));
      assertThat(java.util.stream.Stream.of(A, B).filter(u -> number(u) != null)).hasSize(1);
      db.update("DELETE FROM manager_assignments");
      db.update("DELETE FROM manager_waiting");
      pool.remove("pn" + i);
    }
  }

  @Test void anAssistantAndTheListNeverHoldTheSameNumber() throws Exception {
    for (int i = 0; i < 8; i++) {
      String phoneId = "pn" + i;
      String digits = "3491" + i;
      int won = race(() -> {
        pool.reserve(new Line(phoneId, digits, "waba"));
        return null;
      }, () -> db.update("UPDATE bots SET whatsapp_phone_number_id=?, whatsapp_number=? WHERE id=?",
          phoneId, "+" + digits, A.value()));
      assertThat(won).isEqualTo(1);
      pool.cancel(phoneId);
      db.update("UPDATE bots SET whatsapp_phone_number_id=null, whatsapp_number=null WHERE id=?", A.value());
    }
    add("pn1", "34911", 1, null);
    assertThatThrownBy(() -> db.update("UPDATE bots SET whatsapp_phone_number_id='pn1' WHERE id=?",
        A.value())).isInstanceOf(DataAccessException.class);
  }

  @Test void eachPhoneManagesItsAccountOnlyThroughItsOwnNumber() {
    add("pn1", "34911", 1, A);
    add("pn2", "34912", 1, B);
    add("pn3", "34913", 1, C);
    link("pn1", A, "34555");
    link("pn2", B, "34556");
    link("pn3", C, "34557");
    assertThat(links.on("pn1").byPhone("34555").orElseThrow().userId()).isEqualTo(A);
    assertThat(links.on("pn2").byPhone("34556").orElseThrow().userId()).isEqualTo(B);
    assertThat(links.on("pn3").byPhone("34557").orElseThrow().userId()).isEqualTo(C);
    for (String other : List.of("pn2", "pn3")) {
      assertThat(links.on(other).byPhone("34555")).isEmpty();
      assertThat(links.on(other).byUser(A)).isEmpty();
    }
    var foreign = links.on("pn1").byUser(A).orElseThrow();
    assertThat(links.on("pn2").touch(foreign, NOW.plusSeconds(9))).isFalse();
    assertThat(links.on("pn2").hold(foreign, "text", NOW)).isFalse();
    assertThatThrownBy(() -> links.on("pn2").mint(A, "f".repeat(64), NOW.plusSeconds(600)))
        .isInstanceOf(AssistantConflictException.class);
  }

  @Test void aCodeForOneNumberDoesNothingOnAnother() {
    add("pn1", "34911", 1, A);
    add("pn2", "34912", 1, B);
    links.on("pn1").mint(A, "e".repeat(64), NOW.plusSeconds(600));
    assertThat(links.on("pn2").stage("e".repeat(64), "34555", "d".repeat(64), NOW, NOW, u -> {})).isFalse();
    assertThat(links.on("pn1").stage("e".repeat(64), "34555", "d".repeat(64), NOW, NOW, u -> {})).isTrue();
    assertThat(links.on("pn2").confirm("d".repeat(64), NOW, (p, old) -> {})).isFalse();
    assertThat(links.on("pn1").confirm("d".repeat(64), NOW, (p, old) -> {})).isTrue();
  }

  @Test void takingANumberBackUnlinksAndServesTheNextInLine() {
    add("pn1", "34911", 1, A);
    link("pn1", A, "34555");
    pool.request(B);
    assertThatThrownBy(() -> pool.remove("pn1")).isInstanceOf(AssistantConflictException.class);
    pool.unassign(A, "pn1", () -> {
      links.unlink(A, null, old -> {});
      return () -> {};
    }).run();
    assertThat(number(A)).isNull();
    assertThat(number(B)).isEqualTo("pn1");
    assertThat(links.on("pn1").byPhone("34555")).isEmpty();
    // The earlier chat stays private on the number's next account.
    assertThat(links.protectedEvent("pn1", "34555", null, Instant.now().minusSeconds(60))).isTrue();
  }

  @Test void aFailedUnlinkKeepsTheNumber() {
    add("pn1", "34911", 1, A);
    link("pn1", A, "34555");
    assertThatThrownBy(() -> pool.unassign(A, "pn1", () -> {
      links.unlink(A, null, old -> {});
      throw new IllegalStateException("teardown");
    })).isInstanceOf(IllegalStateException.class);
    assertThat(number(A)).isEqualTo("pn1");
    assertThat(links.on("pn1").byPhone("34555")).isPresent();
  }

  @Test void anInterruptedAdditionDoesNotBlockTheNumberForever() {
    var line = new Line("pn1", "34911", "waba");
    pool.reserve(line);
    assertThatThrownBy(() -> pool.reserve(line)).isInstanceOf(AssistantConflictException.class);
    db.update("UPDATE manager_additions SET created_at = now() - interval '16 minutes'");
    pool.reserve(line);
    pool.publish(line, 1, null);
    assertThat(pool.reserved("pn1")).isTrue();
  }

  @Test void aRemovedNumberCanBecomeTheSettingsNumber() {
    add("pn1", "34911", 1, null);
    var settings = new JdbcManagerLinks(db, transactions, "pn1", "34911");
    assertThatThrownBy(settings::registerNumber).isInstanceOf(IllegalStateException.class);
    pool.remove("pn1");
    settings.registerNumber();
    assertThat(db.queryForObject("SELECT origin FROM manager_numbers WHERE phone_id='pn1'",
        String.class)).isEqualTo("SETTINGS");
    assertThatThrownBy(() -> pool.reserve(new Line("pn1", "34911", "waba")))
        .isInstanceOf(AssistantConflictException.class);
  }

  @Test void aRemovedNumberCanBeAddedAgain() {
    add("pn1", "34911", 1, null);
    pool.remove("pn1");
    assertThat(pool.reserved("pn1")).isFalse();
    assertThat(pool.configured()).isFalse();
    add("pn1", "34911", 2, null);
    assertThat(pool.entries()).singleElement().satisfies(n -> {
      assertThat(n.capacity()).isEqualTo(2);
      assertThat(n.digits()).isEqualTo("34911");
      assertThat(n.used()).isZero();
    });
  }

  @Test void listShowsTheNewestRefusalOfTheWeek() {
    add("pn1", "34911", 2, null);
    assertThat(pool.entries().getFirst().lastRefusal()).isNull();
    for (String row : new String[] {"1,'old','8 days'", "2,'first','2 hours'", "3,'newest','1 hour'",
        "4,NULL,'1 minute'"}) {
      var v = row.split(",");
      db.update("INSERT INTO manager_invitation_sends(invitation_id,phone_hash,phone_id,token_hash,"
          + "opted_in_at,claimed_at,refusal) VALUES (-" + v[0] + ",'h','pn1','pool-" + v[0]
          + "',now(),now()-interval " + v[2] + "," + v[1] + ")");
    }
    assertThat(pool.entries()).singleElement()
        .satisfies(n -> assertThat(n.lastRefusal().reason()).isEqualTo("newest"));
    db.update("DELETE FROM manager_invitation_sends");
  }
}
