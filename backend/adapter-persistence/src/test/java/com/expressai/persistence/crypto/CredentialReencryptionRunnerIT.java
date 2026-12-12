package com.expressai.persistence.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.crypto.CredentialReencryptionRunner.ReencryptionResult;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.util.Map;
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
@Import({UserRepositoryAdapter.class, CredentialReencryptionRunner.class})
class CredentialReencryptionRunnerIT extends AbstractPostgresIntegrationTest {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private SecretCipher cipher;
  @Autowired private UserRepositoryAdapter users;
  @Autowired private CredentialReencryptionRunner runner;
  @Autowired private org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager entityManager;

  private UserId ownerId;

  @BeforeEach
  void setUp() {
    ownerId = UserId.of("u_reencrypt_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of("owner-" + System.nanoTime() + "@example.com"), Instant.now()));
    entityManager.flush();
  }

  @Test
  void plainRowsAreReencryptedOnFirstRunAndNoOpsOnSubsequentRun() {
    String botId = "b_plain_" + System.nanoTime();
    String intId = "i_plain_" + System.nanoTime();
    String plainIgToken = "IG_PLAIN_ABC_123";
    String plainGoogleAccess = "ya29.plain_access_456";
    String plainGoogleRefresh = "1//plain_refresh_789";

    // 1. Seed plain bot row
    jdbc.update(
        "INSERT INTO bots (id, user_id, name, personality, created_at, updated_at, instagram_access_token) VALUES (?, ?, ?, ?, now(), now(), ?)",
        botId, ownerId.value(), "Plain Bot", "friendly", plainIgToken);

    // 2. Seed plain integration row
    String plainConfig = String.format(
        "{\"accessToken\":\"%s\",\"refreshToken\":\"%s\",\"expiresAt\":\"2026-10-01T12:00:00Z\"}",
        plainGoogleAccess, plainGoogleRefresh);
    jdbc.update(
        "INSERT INTO integrations (id, bot_id, type, enabled, config) VALUES (?, ?, ?, ?, ?::jsonb)",
        intId, botId, "GOOGLE_CALENDAR", true, plainConfig);

    // Run reencryption
    ReencryptionResult firstRun = runner.reencrypt();
    assertThat(firstRun.instagram()).isGreaterThanOrEqualTo(1);
    assertThat(firstRun.google()).isGreaterThanOrEqualTo(1);
    assertThat(firstRun.skipped()).isEqualTo(0);

    // Verify raw bot token in DB is now encrypted
    String storedIg = jdbc.queryForObject(
        "SELECT instagram_access_token FROM bots WHERE id = ?", String.class, botId);
    assertThat(storedIg).startsWith("v1:");
    assertThat(cipher.decrypt(storedIg)).isEqualTo(plainIgToken);

    // Verify raw integration config in DB is now encrypted
    Map<String, Object> configMap = jdbc.queryForMap(
        "SELECT config->>'accessToken' AS access_token, config->>'refreshToken' AS refresh_token FROM integrations WHERE id = ?",
        intId);
    String storedAccess = (String) configMap.get("access_token");
    String storedRefresh = (String) configMap.get("refresh_token");
    assertThat(storedAccess).startsWith("v1:");
    assertThat(storedRefresh).startsWith("v1:");
    assertThat(cipher.decrypt(storedAccess)).isEqualTo(plainGoogleAccess);
    assertThat(cipher.decrypt(storedRefresh)).isEqualTo(plainGoogleRefresh);

    // Run reencryption again: should be 0 instagram, 0 google, 0 skipped
    ReencryptionResult secondRun = runner.reencrypt();
    assertThat(secondRun.instagram()).isEqualTo(0);
    assertThat(secondRun.google()).isEqualTo(0);
    assertThat(secondRun.skipped()).isEqualTo(0);
  }

  @Test
  void compareAndSetSkipsRowIfTokenChangedConcurrently() {
    String botId = "b_cas_" + System.nanoTime();
    String initialIgToken = "IG_INITIAL_TOKEN";
    String newerIgToken = "IG_NEWER_TOKEN";

    jdbc.update(
        "INSERT INTO bots (id, user_id, name, personality, created_at, updated_at, instagram_access_token) VALUES (?, ?, ?, ?, now(), now(), ?)",
        botId, ownerId.value(), "CAS Bot", "friendly", initialIgToken);

    try {
      // Simulate concurrent token change between the SELECT and UPDATE in reencrypt()
      runner.setOnBeforeUpdate(() -> {
        jdbc.update("UPDATE bots SET instagram_access_token = ? WHERE id = ?", newerIgToken, botId);
      });

      ReencryptionResult result = runner.reencrypt();
      assertThat(result.skipped()).isEqualTo(1);
      assertThat(result.instagram()).isEqualTo(0);

      // Value in DB is left as the newer un-overwritten value
      String currentIg = jdbc.queryForObject(
          "SELECT instagram_access_token FROM bots WHERE id = ?", String.class, botId);
      assertThat(currentIg).isEqualTo(newerIgToken);
    } finally {
      runner.setOnBeforeUpdate(null);
    }
  }
}
