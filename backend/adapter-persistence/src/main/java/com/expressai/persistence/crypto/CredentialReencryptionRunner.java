package com.expressai.persistence.crypto;

import com.expressai.application.port.out.SecretCipher;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Startup migration runner that re-encrypts legacy plain Instagram access tokens and Google
 * OAuth tokens at rest using compare-and-set conditional updates.
 *
 * <p>Idempotent: runs on every startup, finds unencrypted values (not starting with {@code v1:}),
 * encrypts them, and logs {@code [credential-encrypt] instagram=N google=M skipped=K}.
 */
@Component
public class CredentialReencryptionRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(CredentialReencryptionRunner.class);

  public record ReencryptionResult(int instagram, int google, int skipped) {}

  private final JdbcTemplate jdbc;
  private final SecretCipher cipher;
  private final ObjectMapper objectMapper;

  @org.springframework.beans.factory.annotation.Autowired
  public CredentialReencryptionRunner(JdbcTemplate jdbc, SecretCipher cipher) {
    this(jdbc, cipher, new ObjectMapper());
  }

  public CredentialReencryptionRunner(JdbcTemplate jdbc, SecretCipher cipher, ObjectMapper objectMapper) {
    this.jdbc = jdbc;
    this.cipher = cipher;
    this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
  }

  private Runnable onBeforeUpdate;

  /** Visible for testing compare-and-set interleaving. */
  void setOnBeforeUpdate(Runnable onBeforeUpdate) {
    this.onBeforeUpdate = onBeforeUpdate;
  }

  @Override
  public void run(ApplicationArguments args) {
    reencrypt();
  }

  public ReencryptionResult reencrypt() {
    int instagramCount = 0;
    int googleCount = 0;
    int skippedCount = 0;

    // 1. Re-encrypt legacy plain Instagram tokens on bots
    List<Map<String, Object>> plainBots = jdbc.queryForList(
        "SELECT id, instagram_access_token FROM bots "
            + "WHERE instagram_access_token IS NOT NULL "
            + "AND instagram_access_token != '' "
            + "AND instagram_access_token NOT LIKE 'v1:%'");

    for (Map<String, Object> row : plainBots) {
      String id = (String) row.get("id");
      String oldToken = (String) row.get("instagram_access_token");
      if (oldToken == null || oldToken.isBlank() || oldToken.startsWith("v1:")) {
        continue;
      }
      String encrypted = cipher.encrypt(oldToken);
      if (onBeforeUpdate != null) {
        onBeforeUpdate.run();
      }
      int rows = jdbc.update(
          "UPDATE bots SET instagram_access_token = ? WHERE id = ? AND instagram_access_token = ?",
          encrypted, id, oldToken);
      if (rows == 1) {
        instagramCount++;
      } else {
        skippedCount++;
      }
    }

    // 2. Re-encrypt legacy plain Google tokens on integrations
    List<Map<String, Object>> plainIntegrations = jdbc.queryForList(
        "SELECT id, config::text AS config_json FROM integrations "
            + "WHERE type IN ('GOOGLE_CALENDAR', 'GMAIL') "
            + "AND config IS NOT NULL");

    for (Map<String, Object> row : plainIntegrations) {
      String id = (String) row.get("id");
      String rawConfigJson = (String) row.get("config_json");
      if (rawConfigJson == null || rawConfigJson.isBlank()) {
        continue;
      }

      try {
        Map<String, Object> map = objectMapper.readValue(rawConfigJson, new TypeReference<Map<String, Object>>() {});
        String oldAccess = (String) map.get("accessToken");
        String oldRefresh = (String) map.get("refreshToken");

        boolean accessNeedsEncrypt = oldAccess != null && !oldAccess.isBlank() && !oldAccess.startsWith("v1:");
        boolean refreshNeedsEncrypt = oldRefresh != null && !oldRefresh.isBlank() && !oldRefresh.startsWith("v1:");

        if (!accessNeedsEncrypt && !refreshNeedsEncrypt) {
          continue;
        }

        if (accessNeedsEncrypt) {
          map.put("accessToken", cipher.encrypt(oldAccess));
        }
        if (refreshNeedsEncrypt) {
          map.put("refreshToken", cipher.encrypt(oldRefresh));
        }

        String newConfigJson = objectMapper.writeValueAsString(map);
        if (onBeforeUpdate != null) {
          onBeforeUpdate.run();
        }
        int rows = jdbc.update(
            "UPDATE integrations SET config = ?::jsonb WHERE id = ? AND config = ?::jsonb",
            newConfigJson, id, rawConfigJson);
        if (rows == 1) {
          googleCount++;
        } else {
          skippedCount++;
        }
      } catch (Exception e) {
        log.warn("[credential-encrypt] failed parsing integration config for id={}", id, e);
        skippedCount++;
      }
    }

    ReencryptionResult result = new ReencryptionResult(instagramCount, googleCount, skippedCount);
    log.info("[credential-encrypt] instagram={} google={} skipped={}",
        result.instagram(), result.google(), result.skipped());
    return result;
  }
}
