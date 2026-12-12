package com.expressai.persistence.verification;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.VerificationToken;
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
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(VerificationTokenRepositoryAdapter.class)
class VerificationTokenRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  @Autowired VerificationTokenRepository tokens;

  @Test
  void savesAndLooksUpByEmailAndToken() {
    Instant expires = Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    VerificationToken issued =
        VerificationToken.issue(Email.of("alice@example.com"), "tok-123", expires);

    tokens.save(issued);
    Optional<VerificationToken> found =
        tokens.findByEmailAndToken(Email.of("alice@example.com"), "tok-123");

    assertThat(found).isPresent();
    VerificationToken t = found.orElseThrow();
    assertThat(t.identifier().value()).isEqualTo("alice@example.com");
    assertThat(t.token()).isEqualTo("tok-123");
    assertThat(t.expiresAt()).isEqualTo(expires);
  }

  @Test
  void findByEmailAndTokenReturnsEmptyWhenNoMatch() {
    Instant expires = Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    tokens.save(VerificationToken.issue(Email.of("bob@example.com"), "tok-bob", expires));

    assertThat(tokens.findByEmailAndToken(Email.of("bob@example.com"), "WRONG")).isEmpty();
    assertThat(tokens.findByEmailAndToken(Email.of("other@example.com"), "tok-bob")).isEmpty();
  }

  @Test
  void deleteRemovesTheToken() {
    Instant expires = Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    tokens.save(VerificationToken.issue(Email.of("carol@example.com"), "tok-carol", expires));

    tokens.delete(Email.of("carol@example.com"), "tok-carol");

    assertThat(tokens.findByEmailAndToken(Email.of("carol@example.com"), "tok-carol")).isEmpty();
  }

  @Test
  void multipleTokensForSameEmailCoexist() {
    Instant expires = Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
    tokens.save(VerificationToken.issue(Email.of("dan@example.com"), "tok-A", expires));
    tokens.save(VerificationToken.issue(Email.of("dan@example.com"), "tok-B", expires));

    assertThat(tokens.findByEmailAndToken(Email.of("dan@example.com"), "tok-A")).isPresent();
    assertThat(tokens.findByEmailAndToken(Email.of("dan@example.com"), "tok-B")).isPresent();
  }
}
