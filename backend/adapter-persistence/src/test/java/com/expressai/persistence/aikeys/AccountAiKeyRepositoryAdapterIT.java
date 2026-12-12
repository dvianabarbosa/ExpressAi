package com.expressai.persistence.aikeys;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.AccountAiKeyRepository.Key;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.crypto.AesGcmSecretCipher;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({AccountAiKeyRepositoryAdapter.class, AesGcmSecretCipher.class})
class AccountAiKeyRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-12-11T10:00:00Z").truncatedTo(ChronoUnit.MICROS);
  private static final String KEY = "sk-ant-api03-SECRETSECRETSECRET-ab12";

  @Autowired AccountAiKeyRepositoryAdapter keys;
  @Autowired SecretCipher cipher;
  @Autowired JdbcTemplate jdbc;
  @Autowired EntityManager em;

  @BeforeEach
  void seed() {
    jdbc.update("INSERT INTO users (id, email, created_at, updated_at) "
        + "VALUES ('u1', 'owner@x.test', now(), now())");
    jdbc.update("INSERT INTO bots (id, user_id, name, personality, created_at, updated_at) "
        + "VALUES ('b1', 'u1', 'Shop bot', 'p', now(), now())");
  }

  @Test
  void theStoredRowIsCipherTextWithOnlyTheLastFourInPlain() {
    keys.save("u1", AiProvider.ANTHROPIC, KEY, T0);
    em.flush();

    String stored = jdbc.queryForObject(
        "SELECT key_cipher FROM account_ai_keys WHERE user_id = 'u1' AND provider = 'ANTHROPIC'",
        String.class);
    String last4 = jdbc.queryForObject(
        "SELECT key_last4 FROM account_ai_keys WHERE user_id = 'u1'", String.class);
    assertThat(stored).startsWith("v1:").doesNotContain(KEY).doesNotContain("SECRET");
    assertThat(last4).isEqualTo("ab12");
    assertThat(cipher.decrypt(stored)).isEqualTo(KEY);
    // No other column of the row carries the key.
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM account_ai_keys WHERE position(?::text in "
            + "(user_id || provider || key_last4 || status)) > 0", Integer.class, "SECRET"))
        .isZero();
  }

  @Test
  void findReturnsCipherTextAndNeverPrintsIt() {
    keys.save("u1", AiProvider.OPENAI, KEY, T0);

    Key key = keys.find("u1", AiProvider.OPENAI).orElseThrow();

    assertThat(key.keyCipher()).startsWith("v1:");
    assertThat(key.status()).isEqualTo(AiKeyStatus.ACTIVE);
    assertThat(key.last4()).isEqualTo("ab12");
    assertThat(key.verifiedAt()).isEqualTo(T0);
    assertThat(key.toString()).doesNotContain(key.keyCipher()).contains("****ab12");
    assertThat(keys.find("u1", AiProvider.GEMINI)).isEmpty();
  }

  @Test
  void listCarriesNoSecret() {
    keys.save("u1", AiProvider.GEMINI, KEY, T0);
    keys.save("u1", AiProvider.ANTHROPIC, KEY, T0);

    var list = keys.list("u1");

    assertThat(list).extracting(k -> k.provider())
        .containsExactly(AiProvider.ANTHROPIC, AiProvider.GEMINI);
    assertThat(list.toString()).doesNotContain("SECRET");
    assertThat(keys.list("nobody")).isEmpty();
  }

  @Test
  void markFailingOnlyChangesAnActiveKeyAndSaveClearsIt() {
    keys.save("u1", AiProvider.ANTHROPIC, KEY, T0);

    assertThat(keys.markFailing("u1", AiProvider.ANTHROPIC, AiKeyFailureReason.NO_CREDIT,
        T0.plusSeconds(5))).isTrue();
    assertThat(keys.markFailing("u1", AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY,
        T0.plusSeconds(9))).isFalse();
    assertThat(keys.markFailing("u1", AiProvider.OPENAI, AiKeyFailureReason.INVALID_KEY, T0))
        .isFalse();
    Key failing = keys.find("u1", AiProvider.ANTHROPIC).orElseThrow();
    assertThat(failing.status()).isEqualTo(AiKeyStatus.FAILING);
    assertThat(failing.failingReason()).isEqualTo(AiKeyFailureReason.NO_CREDIT);
    assertThat(failing.failingSince()).isEqualTo(T0.plusSeconds(5));

    keys.save("u1", AiProvider.ANTHROPIC, "sk-ant-new-key-9999", T0.plusSeconds(60));

    Key replaced = keys.find("u1", AiProvider.ANTHROPIC).orElseThrow();
    assertThat(replaced.status()).isEqualTo(AiKeyStatus.ACTIVE);
    assertThat(replaced.failingSince()).isNull();
    assertThat(replaced.failingReason()).isNull();
    assertThat(replaced.last4()).isEqualTo("9999");
  }

  @Test
  void aFailingKeyIsClaimedForItsEmailOnceAndAReplacementRearmsIt() {
    keys.save("u1", AiProvider.ANTHROPIC, KEY, T0);
    keys.save("u1", AiProvider.OPENAI, KEY, T0);
    assertThat(keys.unnotifiedFailing()).isEmpty();
    assertThat(keys.claimFailingNotice("u1", AiProvider.ANTHROPIC, T0)).isFalse(); // not failing

    keys.markFailing("u1", AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY, T0);

    assertThat(keys.unnotifiedFailing()).singleElement().satisfies(f -> {
      assertThat(f.userId()).isEqualTo("u1");
      assertThat(f.provider()).isEqualTo(AiProvider.ANTHROPIC);
      assertThat(f.reason()).isEqualTo(AiKeyFailureReason.INVALID_KEY);
    });
    assertThat(keys.claimFailingNotice("u1", AiProvider.ANTHROPIC, T0.plusSeconds(1))).isTrue();
    em.flush();
    em.clear();
    assertThat(keys.claimFailingNotice("u1", AiProvider.ANTHROPIC, T0.plusSeconds(2))).isFalse();
    assertThat(keys.unnotifiedFailing()).isEmpty();

    keys.save("u1", AiProvider.ANTHROPIC, "sk-ant-new-key-9999", T0.plusSeconds(60));
    keys.markFailing("u1", AiProvider.ANTHROPIC, AiKeyFailureReason.NO_CREDIT, T0.plusSeconds(90));
    assertThat(keys.unnotifiedFailing()).hasSize(1);
  }

  @Test
  void deleteAndOwnerOfBot() {
    keys.save("u1", AiProvider.ANTHROPIC, KEY, T0);

    assertThat(keys.delete("u1", AiProvider.ANTHROPIC)).isTrue();
    assertThat(keys.delete("u1", AiProvider.ANTHROPIC)).isFalse();
    assertThat(keys.find("u1", AiProvider.ANTHROPIC)).isEmpty();
    assertThat(keys.ownerOfBot("b1")).contains("u1");
    assertThat(keys.ownerOfBot("nope")).isEmpty();
  }
}
