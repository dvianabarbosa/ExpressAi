package com.expressai.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.persistence.spend.JdbcAiKeyRemovalNotices;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V2 deletes every stored owner AI key and leaves one notice per owner (spec credential-storage,
 *  design D5). Runs on its own database so V1 can be applied, seeded, then upgraded. */
class RemoveCustomerAiKeysMigrationIT extends AbstractPostgresIntegrationTest {

  private static final String DATABASE = "remove_customer_ai_keys_v2";

  private static void createDatabase() throws SQLException {
    try (Connection admin = DriverManager.getConnection(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Statement statement = admin.createStatement()) {
      statement.execute("DROP DATABASE IF EXISTS " + DATABASE);
      statement.execute("CREATE DATABASE " + DATABASE);
    }
  }

  private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
    return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
        .target(target).load();
  }

  @Test
  void keysAreDeletedAndEachOwnerGetsOneNoticeNamingTheirProviders() throws SQLException {
    createDatabase();
    DriverManagerDataSource dataSource = new DriverManagerDataSource(
        "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/"
            + DATABASE, POSTGRES.getUsername(), POSTGRES.getPassword());
    flyway(dataSource, "1").migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    for (String user : List.of("u1", "u2", "u3")) {
      jdbc.update("INSERT INTO users (id, email, created_at, updated_at) "
          + "VALUES (?, ?, now(), now())", user, user + "@x.test");
    }
    jdbc.update("INSERT INTO bots (id, user_id, name, personality, language, created_at, "
        + "updated_at) VALUES ('b1', 'u1', 'Shop', 'p', 'en', now(), now())");
    for (String[] key : new String[][] {
        {"u1", "OPENAI"}, {"u1", "ANTHROPIC"}, {"u2", "GEMINI"}}) {
      jdbc.update("INSERT INTO account_ai_keys (user_id, provider, key_cipher, key_last4, "
          + "verified_at, updated_at) VALUES (?, ?, 'v1:ciphertext', '1234', now(), now())",
          key[0], key[1]);
    }

    flyway(dataSource, "latest").migrate();

    List<Map<String, Object>> notices = jdbc.queryForList(
        "SELECT user_id, providers, notified_at FROM ai_key_removal_notices ORDER BY user_id");
    assertThat(notices).hasSize(2);
    assertThat(notices.get(0)).containsEntry("user_id", "u1")
        .containsEntry("providers", "ANTHROPIC,OPENAI").containsEntry("notified_at", null);
    assertThat(notices.get(1)).containsEntry("user_id", "u2")
        .containsEntry("providers", "GEMINI");
    assertThat(jdbc.queryForObject("SELECT to_regclass('public.account_ai_keys')::text",
        String.class)).isNull();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns "
        + "WHERE table_name = 'users' AND column_name = 'platform_ai_grace_until'",
        Integer.class)).isZero();

    // The adapter the notice service uses: language from the first bot, claim exactly once.
    JdbcAiKeyRemovalNotices adapter =
        new JdbcAiKeyRemovalNotices(new NamedParameterJdbcTemplate(dataSource));
    var pending = adapter.unnotified();
    assertThat(pending).extracting("userId").containsExactly("u1", "u2");
    assertThat(pending.get(0).language()).isEqualTo("en");
    assertThat(pending.get(0).providers()).containsExactly("ANTHROPIC", "OPENAI");
    assertThat(adapter.claim("u1", Instant.parse("2026-12-13T10:00:00Z"))).isTrue();
    assertThat(adapter.claim("u1", Instant.parse("2026-12-13T10:05:00Z"))).isFalse();
    assertThat(adapter.unnotified()).extracting("userId").containsExactly("u2");
  }
}
