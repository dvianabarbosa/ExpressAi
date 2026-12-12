package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

  private static final UserId ID = UserId.of("u_123");
  private static final Email EMAIL = Email.of("alice@example.com");
  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  @Test
  void newUserIsUnverifiedAndHasNoPassword() {
    User user = User.newSignup(ID, EMAIL, NOW);

    assertThat(user.id()).isEqualTo(ID);
    assertThat(user.email()).isEqualTo(EMAIL);
    assertThat(user.hasVerifiedEmail()).isFalse();
    assertThat(user.hasPassword()).isFalse();
    assertThat(user.createdAt()).isEqualTo(NOW);
    assertThat(user.updatedAt()).isEqualTo(NOW);
  }

  @Test
  void verifyEmailMarksUserAsVerifiedAndUpdatesTimestamp() {
    User user = User.newSignup(ID, EMAIL, NOW);
    Instant later = NOW.plusSeconds(3600);

    user.verifyEmail(later);

    assertThat(user.hasVerifiedEmail()).isTrue();
    assertThat(user.emailVerifiedAt()).contains(later);
    assertThat(user.updatedAt()).isEqualTo(later);
  }

  @Test
  void verifyEmailIsIdempotentAndKeepsFirstTimestamp() {
    User user = User.newSignup(ID, EMAIL, NOW);
    Instant first = NOW.plusSeconds(60);
    Instant second = NOW.plusSeconds(120);

    user.verifyEmail(first);
    user.verifyEmail(second);

    assertThat(user.emailVerifiedAt()).contains(first);
  }

  @Test
  void setPasswordHashStoresValueAndUpdatesTimestamp() {
    User user = User.newSignup(ID, EMAIL, NOW);
    Instant later = NOW.plusSeconds(60);

    user.setPasswordHash("bcrypt$abc", later);

    assertThat(user.hasPassword()).isTrue();
    assertThat(user.passwordHash()).contains("bcrypt$abc");
    assertThat(user.updatedAt()).isEqualTo(later);
  }

  @Test
  void setPasswordHashRejectsBlankValue() {
    User user = User.newSignup(ID, EMAIL, NOW);

    assertThatThrownBy(() -> user.setPasswordHash("  ", NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> user.setPasswordHash(null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rehydrateRebuildsUserFromPersistedState() {
    Instant verifiedAt = NOW.plusSeconds(60);
    Instant updatedAt = NOW.plusSeconds(120);
    User user = User.rehydrate(ID, EMAIL, "Alice", "bcrypt$xyz", verifiedAt, NOW, updatedAt);

    assertThat(user.id()).isEqualTo(ID);
    assertThat(user.name()).contains("Alice");
    assertThat(user.passwordHash()).contains("bcrypt$xyz");
    assertThat(user.emailVerifiedAt()).contains(verifiedAt);
    assertThat(user.createdAt()).isEqualTo(NOW);
    assertThat(user.updatedAt()).isEqualTo(updatedAt);
  }
}
