package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class VerificationTokenTest {

  private static final Email EMAIL = Email.of("alice@example.com");
  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  @Test
  void issueRequiresNonBlankToken() {
    assertThatThrownBy(() -> VerificationToken.issue(EMAIL, " ", NOW.plusSeconds(60)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> VerificationToken.issue(EMAIL, null, NOW.plusSeconds(60)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void isExpiredReflectsClock() {
    VerificationToken token = VerificationToken.issue(EMAIL, "abc", NOW.plusSeconds(3600));

    assertThat(token.isExpiredAt(NOW)).isFalse();
    assertThat(token.isExpiredAt(NOW.plusSeconds(3600))).isTrue();
    assertThat(token.isExpiredAt(NOW.plusSeconds(3601))).isTrue();
  }

  @Test
  void matchesByEmailAndToken() {
    VerificationToken token = VerificationToken.issue(EMAIL, "abc", NOW.plusSeconds(60));

    assertThat(token.matches(EMAIL, "abc")).isTrue();
    assertThat(token.matches(EMAIL, "xyz")).isFalse();
    assertThat(token.matches(Email.of("other@example.com"), "abc")).isFalse();
  }
}
