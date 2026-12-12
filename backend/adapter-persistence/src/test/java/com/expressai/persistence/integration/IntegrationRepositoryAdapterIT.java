package com.expressai.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.User;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import com.expressai.persistence.AbstractPostgresIntegrationTest;
import com.expressai.persistence.bot.BotRepositoryAdapter;
import com.expressai.persistence.user.UserRepositoryAdapter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import({IntegrationRepositoryAdapter.class, BotRepositoryAdapter.class, UserRepositoryAdapter.class,
    com.expressai.persistence.crypto.AesGcmSecretCipher.class})
class IntegrationRepositoryAdapterIT extends AbstractPostgresIntegrationTest {

  private static final Instant T0 =
      Instant.parse("2026-04-28T10:00:00Z").truncatedTo(ChronoUnit.MICROS);

  @Autowired IntegrationRepository integrations;
  @Autowired JpaIntegrationRepository jpa;
  @Autowired BotRepository bots;
  @Autowired UserRepository users;

  private BotId botId;

  @BeforeEach
  void seedBot() {
    UserId ownerId = UserId.of("u_int_" + System.nanoTime());
    users.save(User.newSignup(ownerId, Email.of(ownerId.value() + "@example.com"), T0));
    botId = BotId.of("b_int_" + System.nanoTime());
    bots.save(Bot.create(botId, ownerId, "Bot", "personality", T0));
  }

  @Test
  void persistsPlaceholderIntegration() {
    Integration placeholder =
        Integration.placeholder(IntegrationId.of("i_1"), botId, IntegrationType.GOOGLE_CALENDAR);

    integrations.save(placeholder);
    Integration reloaded = integrations.findById(IntegrationId.of("i_1")).orElseThrow();

    assertThat(reloaded.id()).isEqualTo(IntegrationId.of("i_1"));
    assertThat(reloaded.botId()).isEqualTo(botId);
    assertThat(reloaded.type()).isEqualTo(IntegrationType.GOOGLE_CALENDAR);
    assertThat(reloaded.isEnabled()).isFalse();
    assertThat(reloaded.tokens()).isEmpty();
  }

  @Test
  void persistsConnectedIntegrationWithTokens() {
    Instant expires = T0.plusSeconds(3600);
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_2"), botId, IntegrationType.GMAIL);
    integration.connect(OAuthTokens.of("acc-1", "ref-1", expires));

    integrations.save(integration);
    Integration reloaded = integrations.findById(IntegrationId.of("i_2")).orElseThrow();

    assertThat(reloaded.isEnabled()).isTrue();
    OAuthTokens tokens = reloaded.tokens().orElseThrow();
    assertThat(tokens.accessToken()).isEqualTo("acc-1");
    assertThat(tokens.refreshToken()).isEqualTo("ref-1");
    assertThat(tokens.expiresAt()).isEqualTo(expires);
  }

  @Test
  void findByBotIdAndTypeUsesCompositeKey() {
    integrations.save(Integration.placeholder(IntegrationId.of("i_3"), botId, IntegrationType.GOOGLE_CALENDAR));
    integrations.save(Integration.placeholder(IntegrationId.of("i_4"), botId, IntegrationType.GMAIL));

    Integration cal = integrations.findByBotIdAndType(botId, IntegrationType.GOOGLE_CALENDAR).orElseThrow();
    Integration mail = integrations.findByBotIdAndType(botId, IntegrationType.GMAIL).orElseThrow();

    assertThat(cal.id()).isEqualTo(IntegrationId.of("i_3"));
    assertThat(mail.id()).isEqualTo(IntegrationId.of("i_4"));
  }

  @Test
  void findByBotIdReturnsAllIntegrations() {
    integrations.save(Integration.placeholder(IntegrationId.of("i_5"), botId, IntegrationType.GOOGLE_CALENDAR));
    integrations.save(Integration.placeholder(IntegrationId.of("i_6"), botId, IntegrationType.GMAIL));

    assertThat(integrations.findByBotId(botId))
        .extracting(Integration::id)
        .containsExactlyInAnyOrder(IntegrationId.of("i_5"), IntegrationId.of("i_6"));
  }

  @Test
  void persistsSmtpCredentialsWithEncryptedPassword() {
    Integration.SmtpCredentials creds = new Integration.SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "s3cr3t",
        Email.of("bot@example.com"), Integration.SmtpSecurity.STARTTLS);
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_smtp"), botId, IntegrationType.SMTP);
    integration.connectSmtp(creds);
    integrations.save(integration);

    Integration reloaded = integrations.findById(IntegrationId.of("i_smtp")).orElseThrow();
    assertThat(reloaded.isEnabled()).isTrue();
    assertThat(reloaded.tokens()).isEmpty();
    Integration.SmtpCredentials out = reloaded.smtpCredentials().orElseThrow();
    assertThat(out.host()).isEqualTo("smtp.example.com");
    assertThat(out.port()).isEqualTo(587);
    assertThat(out.username()).isEqualTo("bot@example.com");
    assertThat(out.password()).isEqualTo("s3cr3t");
    assertThat(out.fromAddress()).isEqualTo(Email.of("bot@example.com"));
    assertThat(out.security()).isEqualTo(Integration.SmtpSecurity.STARTTLS);
  }

  @Test
  void smtpPasswordIsNotStoredInPlaintext() {
    Integration.SmtpCredentials creds = new Integration.SmtpCredentials(
        "smtp.example.com", 465, "bot@example.com", "plaintext-pass",
        Email.of("from@example.com"), Integration.SmtpSecurity.SSL);
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_smtp2"), botId, IntegrationType.SMTP);
    integration.connectSmtp(creds);
    integrations.save(integration);

    IntegrationJpaEntity row = jpa.findById("i_smtp2").orElseThrow();
    assertThat(String.valueOf(row.getConfig().get("password")))
        .startsWith("v1:")
        .doesNotContain("plaintext-pass");
  }

  @Test
  void disconnectRoundTripsThroughSave() {
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_7"), botId, IntegrationType.GMAIL);
    integration.connect(OAuthTokens.of("acc", "ref", T0.plusSeconds(60)));
    integrations.save(integration);

    integration.disconnect();
    integrations.save(integration);

    Integration reloaded = integrations.findById(IntegrationId.of("i_7")).orElseThrow();
    assertThat(reloaded.isEnabled()).isFalse();
    assertThat(reloaded.tokens()).isEmpty();
  }

  @Test
  void roundTripsImapEndpointAndWatermark() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_imap"), botId, IntegrationType.SMTP);
    integration.connectSmtp(new Integration.SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "s3cr3t",
        Email.of("bot@example.com"), Integration.SmtpSecurity.STARTTLS));
    integration.enableImap(new Integration.ImapEndpoint("imap.example.com", 993, Integration.SmtpSecurity.SSL));
    integration.advanceImapWatermark("17:204");
    integrations.save(integration);

    Integration loaded = integrations.findById(integration.id()).orElseThrow();
    assertThat(loaded.imapEndpoint()).contains(
        new Integration.ImapEndpoint("imap.example.com", 993, Integration.SmtpSecurity.SSL));
    assertThat(loaded.imapWatermark()).contains("17:204");
    assertThat(loaded.imapCredentials().orElseThrow().password()).isEqualTo("s3cr3t");
  }

  @Test
  void smtpRowWithoutImapKeysLoadsWithReadingOff() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i_smtp_no_imap"), botId, IntegrationType.SMTP);
    integration.connectSmtp(new Integration.SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "s3cr3t",
        Email.of("bot@example.com"), Integration.SmtpSecurity.STARTTLS));
    integrations.save(integration);

    Integration loaded = integrations.findById(integration.id()).orElseThrow();
    assertThat(loaded.imapEndpoint()).isEmpty();
    assertThat(loaded.imapCredentials()).isEmpty();
  }

  // ── calendar picker (2026-09-05, V112) ────────────────────────────────────────────────────

  @Test
  void roundTripsTheChosenCalendar() {
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_cal"), botId, IntegrationType.GOOGLE_CALENDAR);
    integration.connect(OAuthTokens.of("acc", "ref", T0.plusSeconds(3600)));
    integration.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");
    integrations.save(integration);

    Integration loaded = integrations.findById(IntegrationId.of("i_cal")).orElseThrow();
    assertThat(loaded.calendarId()).contains("abc@group.calendar.google.com");
    assertThat(loaded.calendarName()).contains("Reservas WhatsApp");
    assertThat(loaded.tokens().orElseThrow().accessToken()).isEqualTo("acc");
  }

  /** Rows written before V112 (and every connection that never picked) load with no calendar —
   *  the primary fallback is decided by the caller, never persisted. */
  @Test
  void connectedCalendarWithoutAChoiceLoadsWithNoCalendar() {
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_cal_none"), botId, IntegrationType.GOOGLE_CALENDAR);
    integration.connect(OAuthTokens.of("acc", "ref", T0.plusSeconds(3600)));
    integrations.save(integration);

    Integration loaded = integrations.findById(IntegrationId.of("i_cal_none")).orElseThrow();
    assertThat(loaded.calendarId()).isEmpty();
    assertThat(loaded.calendarName()).isEmpty();
  }

  @Test
  void disconnectClearsTheChosenCalendarInTheRow() {
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_cal_off"), botId, IntegrationType.GOOGLE_CALENDAR);
    integration.connect(OAuthTokens.of("acc", "ref", T0.plusSeconds(3600)));
    integration.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");
    integrations.save(integration);

    integration.disconnect();
    integrations.save(integration);

    Integration loaded = integrations.findById(IntegrationId.of("i_cal_off")).orElseThrow();
    assertThat(loaded.isEnabled()).isFalse();
    assertThat(loaded.calendarId()).isEmpty();
    assertThat(jpa.findById("i_cal_off").orElseThrow().getCalendarId()).isNull();
  }

  @Test
  void persistsConnectedGoogleIntegrationWithEncryptedTokens() {
    Instant expires = T0.plusSeconds(3600);
    Integration integration =
        Integration.placeholder(IntegrationId.of("i_gcal_enc"), botId, IntegrationType.GOOGLE_CALENDAR);
    integration.connect(OAuthTokens.of("ya29.plain_access_token", "1//plain_refresh_token", expires));
    integrations.save(integration);

    IntegrationJpaEntity row = jpa.findById("i_gcal_enc").orElseThrow();
    assertThat(String.valueOf(row.getConfig().get("accessToken")))
        .startsWith("v1:")
        .doesNotContain("ya29.plain_access_token");
    assertThat(String.valueOf(row.getConfig().get("refreshToken")))
        .startsWith("v1:")
        .doesNotContain("1//plain_refresh_token");

    Integration reloaded = integrations.findById(IntegrationId.of("i_gcal_enc")).orElseThrow();
    assertThat(reloaded.isEnabled()).isTrue();
    OAuthTokens tokens = reloaded.tokens().orElseThrow();
    assertThat(tokens.accessToken()).isEqualTo("ya29.plain_access_token");
    assertThat(tokens.refreshToken()).isEqualTo("1//plain_refresh_token");
  }

  @Test
  void loadsLegacyPlainGoogleTokens() {
    IntegrationJpaEntity row = new IntegrationJpaEntity("i_gcal_legacy", botId.value(), IntegrationType.GOOGLE_CALENDAR);
    row.setEnabled(true);
    row.setConfig(java.util.Map.of(
        "accessToken", "ya29.legacy_plain_access",
        "refreshToken", "1//legacy_plain_refresh",
        "expiresAt", T0.plusSeconds(3600).toString()
    ));
    jpa.save(row);

    Integration reloaded = integrations.findById(IntegrationId.of("i_gcal_legacy")).orElseThrow();
    assertThat(reloaded.isEnabled()).isTrue();
    OAuthTokens tokens = reloaded.tokens().orElseThrow();
    assertThat(tokens.accessToken()).isEqualTo("ya29.legacy_plain_access");
    assertThat(tokens.refreshToken()).isEqualTo("1//legacy_plain_refresh");
  }
}
