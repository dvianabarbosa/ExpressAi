package com.expressai.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.AccountPlan;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(UserRepositoryAdapter.class)
class UserRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  @Autowired UserRepository userRepository;
  @Autowired TestEntityManager entityManager;

  @Test
  void savesAndReloadsBrandNewSignup() {
    Instant now = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    User signup = User.newSignup(UserId.of("u_1"), Email.of("alice@example.com"), now);

    User saved = userRepository.save(signup);
    Optional<User> reloaded = userRepository.findById(UserId.of("u_1"));

    assertThat(saved.id()).isEqualTo(UserId.of("u_1"));
    assertThat(reloaded).isPresent();
    User u = reloaded.orElseThrow();
    assertThat(u.email().value()).isEqualTo("alice@example.com");
    assertThat(u.hasVerifiedEmail()).isFalse();
    assertThat(u.hasPassword()).isFalse();
    assertThat(u.createdAt()).isEqualTo(now);
    assertThat(u.updatedAt()).isEqualTo(now);
  }

  @Test
  void persistsFullyHydratedUser() {
    Instant created = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    Instant verified = created.plusSeconds(60);
    User user = User.rehydrate(
        UserId.of("u_2"),
        Email.of("bob@example.com"),
        "Bob",
        "$2a$10$hashedpassword",
        verified,
        created,
        verified);

    userRepository.save(user);
    User reloaded = userRepository.findById(UserId.of("u_2")).orElseThrow();

    assertThat(reloaded.name()).hasValue("Bob");
    assertThat(reloaded.passwordHash()).hasValue("$2a$10$hashedpassword");
    assertThat(reloaded.emailVerifiedAt()).hasValue(verified);
    assertThat(reloaded.hasVerifiedEmail()).isTrue();
  }

  @Test
  void findByEmailIsCaseInsensitiveBecauseEmailValueIsNormalized() {
    Instant now = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    userRepository.save(User.newSignup(UserId.of("u_3"), Email.of("Carol@Example.com"), now));

    Optional<User> found = userRepository.findByEmail(Email.of("CAROL@example.com"));

    assertThat(found).isPresent();
    assertThat(found.orElseThrow().id()).isEqualTo(UserId.of("u_3"));
  }

  @Test
  void findByIdReturnsEmptyForUnknownUser() {
    assertThat(userRepository.findById(UserId.of("missing"))).isEmpty();
  }

  @Test
  void saveActsAsUpsertOnExistingUser() {
    Instant t0 = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    User user = User.newSignup(UserId.of("u_4"), Email.of("dan@example.com"), t0);
    userRepository.save(user);

    Instant t1 = t0.plusSeconds(30);
    user.setPasswordHash("$2a$10$newhash", t1);
    user.verifyEmail(t1);
    userRepository.save(user);

    User reloaded = userRepository.findById(UserId.of("u_4")).orElseThrow();
    assertThat(reloaded.passwordHash()).hasValue("$2a$10$newhash");
    assertThat(reloaded.emailVerifiedAt()).hasValue(t1);
    assertThat(reloaded.updatedAt()).isEqualTo(t1);
  }

  @Test
  void aSavedUserDefaultsToTheFreePlan() {
    Instant now = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    userRepository.save(User.newSignup(UserId.of("u_5"), Email.of("eve@example.com"), now));

    User reloaded = userRepository.findById(UserId.of("u_5")).orElseThrow();

    assertThat(reloaded.plan()).isEqualTo(AccountPlan.FREE);
  }

  @Test
  void aRowUpdatedBySqlToCustomLoadsAsCustom() {
    Instant now = Instant.parse("2026-04-27T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    userRepository.save(User.newSignup(UserId.of("u_6"), Email.of("frank@example.com"), now));
    entityManager.flush();
    entityManager.getEntityManager()
        .createNativeQuery("update users set plan = 'CUSTOM' where id = :id")
        .setParameter("id", "u_6")
        .executeUpdate();
    entityManager.clear();

    User reloaded = userRepository.findById(UserId.of("u_6")).orElseThrow();

    assertThat(reloaded.plan()).isEqualTo(AccountPlan.CUSTOM);
  }
}
