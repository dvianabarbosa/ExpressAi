package com.expressai.external.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.PasswordHasher;
import org.junit.jupiter.api.Test;

class BCryptPasswordHasherTest {

  private final PasswordHasher hasher = new BCryptPasswordHasher();

  @Test
  void hashIsBcryptShaped() {
    String hash = hasher.hash("correct horse battery staple");
    assertThat(hash).startsWith("$2a$").hasSizeGreaterThan(50);
  }

  @Test
  void matchesAcceptsCorrectPassword() {
    String hash = hasher.hash("hunter2");
    assertThat(hasher.matches("hunter2", hash)).isTrue();
  }

  @Test
  void matchesRejectsIncorrectPassword() {
    String hash = hasher.hash("hunter2");
    assertThat(hasher.matches("hunter3", hash)).isFalse();
  }

  @Test
  void hashesAreNonDeterministic() {
    assertThat(hasher.hash("same")).isNotEqualTo(hasher.hash("same"));
  }
}
