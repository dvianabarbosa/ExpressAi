package com.expressai.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class IntegrationTest {

  private static final IntegrationId ID = IntegrationId.of("i_1");
  private static final BotId BOT = BotId.of("b_1");
  private static final Instant NOW = Instant.parse("2026-04-25T10:00:00Z");

  @Test
  void newIntegrationIsDisabledAndHasNoTokens() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GMAIL);

    assertThat(i.id()).isEqualTo(ID);
    assertThat(i.botId()).isEqualTo(BOT);
    assertThat(i.type()).isEqualTo(IntegrationType.GMAIL);
    assertThat(i.isEnabled()).isFalse();
    assertThat(i.tokens()).isEmpty();
  }

  @Test
  void connectStoresTokensAndEnables() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);
    OAuthTokens tokens = OAuthTokens.of("access", "refresh", NOW.plusSeconds(3600));

    i.connect(tokens);

    assertThat(i.isEnabled()).isTrue();
    assertThat(i.tokens()).contains(tokens);
  }

  @Test
  void disconnectClearsTokensAndDisables() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);
    i.connect(OAuthTokens.of("a", "r", NOW.plusSeconds(3600)));

    i.disconnect();

    assertThat(i.isEnabled()).isFalse();
    assertThat(i.tokens()).isEmpty();
  }

  @Test
  void refreshAccessTokenUpdatesAccessAndExpiryButKeepsRefresh() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GMAIL);
    i.connect(OAuthTokens.of("old-access", "refresh-token", NOW.plusSeconds(60)));

    Instant newExp = NOW.plusSeconds(3600);
    i.refreshAccessToken("new-access", newExp);

    assertThat(i.tokens().orElseThrow().accessToken()).isEqualTo("new-access");
    assertThat(i.tokens().orElseThrow().refreshToken()).isEqualTo("refresh-token");
    assertThat(i.tokens().orElseThrow().expiresAt()).isEqualTo(newExp);
  }

  @Test
  void refreshOnDisconnectedIntegrationFails() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GMAIL);

    assertThatThrownBy(() -> i.refreshAccessToken("a", NOW.plusSeconds(3600)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void connectSmtpStoresCredentialsEnablesAndClearsTokens() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.SMTP);
    SmtpCredentials creds = new SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "pw", Email.of("bot@example.com"),
        SmtpSecurity.STARTTLS);

    i.connectSmtp(creds);

    assertThat(i.isEnabled()).isTrue();
    assertThat(i.smtpCredentials()).contains(creds);
    assertThat(i.tokens()).isEmpty();
  }

  @Test
  void connectOAuthAfterSmtpClearsSmtpCredentials() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.SMTP);
    i.connectSmtp(new SmtpCredentials(
        "h", 25, "u", "p", Email.of("u@example.com"), SmtpSecurity.NONE));

    i.connect(OAuthTokens.of("a", "r", NOW.plusSeconds(3600)));

    assertThat(i.tokens()).isPresent();
    assertThat(i.smtpCredentials()).isEmpty();
  }

  @Test
  void disconnectClearsSmtpCredentials() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.SMTP);
    i.connectSmtp(new SmtpCredentials(
        "h", 25, "u", "p", Email.of("u@example.com"), SmtpSecurity.NONE));

    i.disconnect();

    assertThat(i.isEnabled()).isFalse();
    assertThat(i.smtpCredentials()).isEmpty();
  }

  @Test
  void smtpCredentialsRejectInvalidPortAndBlankFields() {
    Email from = Email.of("u@example.com");
    assertThatThrownBy(() -> new SmtpCredentials("h", 0, "u", "p", from, SmtpSecurity.NONE))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SmtpCredentials("h", 70000, "u", "p", from, SmtpSecurity.NONE))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SmtpCredentials(" ", 25, "u", "p", from, SmtpSecurity.NONE))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SmtpCredentials("h", 25, " ", "p", from, SmtpSecurity.NONE))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SmtpCredentials("h", 25, "u", " ", from, SmtpSecurity.NONE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void tokenIsExpiredWithSixtySecondBuffer() {
    OAuthTokens fresh = OAuthTokens.of("a", "r", NOW.plusSeconds(120));
    OAuthTokens nearlyExpired = OAuthTokens.of("a", "r", NOW.plusSeconds(30));
    OAuthTokens expired = OAuthTokens.of("a", "r", NOW.minusSeconds(1));

    assertThat(fresh.isExpiredAt(NOW)).isFalse();
    assertThat(nearlyExpired.isExpiredAt(NOW)).isTrue();
    assertThat(expired.isExpiredAt(NOW)).isTrue();
  }

  // ── calendar picker (2026-09-05) ──────────────────────────────────────────────────────────

  @Test
  void chooseCalendarOnGoogleCalendarIntegrationIsReadableBack() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);
    i.connect(OAuthTokens.of("a", "r", NOW.plusSeconds(3600)));

    i.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");

    assertThat(i.calendarId()).contains("abc@group.calendar.google.com");
    assertThat(i.calendarName()).contains("Reservas WhatsApp");
  }

  @Test
  void newIntegrationHasNoCalendarChosen() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);

    assertThat(i.calendarId()).isEmpty();
    assertThat(i.calendarName()).isEmpty();
  }

  @Test
  void chooseCalendarOnANonCalendarIntegrationThrows() {
    Integration gmail = Integration.placeholder(ID, BOT, IntegrationType.GMAIL);

    assertThatThrownBy(() -> gmail.chooseCalendar("abc@group.calendar.google.com", "Reservas"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(gmail.calendarId()).isEmpty();
  }

  @Test
  void chooseCalendarRejectsBlankId() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);

    assertThatThrownBy(() -> i.chooseCalendar(" ", "Reservas"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void disconnectClearsTheChosenCalendar() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);
    i.connect(OAuthTokens.of("a", "r", NOW.plusSeconds(3600)));
    i.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");

    i.disconnect();

    assertThat(i.calendarId()).isEmpty();
    assertThat(i.calendarName()).isEmpty();
  }

  /** The token-refresh path calls {@code connect(refreshed)} on a live integration; that must not
   *  silently drop the owner's choice. */
  @Test
  void reconnectingWithFreshTokensKeepsTheChosenCalendar() {
    Integration i = Integration.placeholder(ID, BOT, IntegrationType.GOOGLE_CALENDAR);
    i.connect(OAuthTokens.of("a", "r", NOW.plusSeconds(3600)));
    i.chooseCalendar("abc@group.calendar.google.com", "Reservas WhatsApp");

    i.connect(OAuthTokens.of("a2", "r", NOW.plusSeconds(7200)));

    assertThat(i.calendarId()).contains("abc@group.calendar.google.com");
  }

  private SmtpCredentials smtp() {
    return new SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "s3cr3t",
        Email.of("bot@example.com"), SmtpSecurity.STARTTLS);
  }

  @Test
  void enableImapRequiresSmtpCredentials() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i1"), BotId.of("b1"), IntegrationType.SMTP);
    assertThatThrownBy(() -> integration.enableImap(
        new Integration.ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL)))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void imapCredentialsComposeEndpointWithSmtpSecret() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i1"), BotId.of("b1"), IntegrationType.SMTP);
    integration.connectSmtp(new SmtpCredentials(
        "smtp.example.com", 587, "bot@example.com", "s3cr3t",
        Email.of("bot@example.com"), SmtpSecurity.STARTTLS));
    integration.enableImap(new Integration.ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL));

    Integration.ImapCredentials creds = integration.imapCredentials().orElseThrow();
    assertThat(creds.host()).isEqualTo("imap.example.com");
    assertThat(creds.port()).isEqualTo(993);
    assertThat(creds.security()).isEqualTo(SmtpSecurity.SSL);
    assertThat(creds.username()).isEqualTo("bot@example.com");
    assertThat(creds.password()).isEqualTo("s3cr3t");
  }

  @Test
  void connectSmtpResetsImapStateAndDisconnectClearsIt() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i1"), BotId.of("b1"), IntegrationType.SMTP);
    integration.connectSmtp(smtp());
    integration.enableImap(new Integration.ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL));
    integration.advanceImapWatermark("17:204");
    assertThat(integration.imapWatermark()).contains("17:204");

    integration.connectSmtp(smtp());   // re-connect: fresh state, no stale watermark
    assertThat(integration.imapEndpoint()).isEmpty();
    assertThat(integration.imapWatermark()).isEmpty();

    integration.connectSmtp(smtp());
    integration.enableImap(new Integration.ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL));
    integration.disconnect();
    assertThat(integration.imapEndpoint()).isEmpty();
    assertThat(integration.imapCredentials()).isEmpty();
    assertThat(integration.imapWatermark()).isEmpty();
  }

  @Test
  void advanceWatermarkRequiresImapEnabled() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i1"), BotId.of("b1"), IntegrationType.SMTP);
    assertThatThrownBy(() -> integration.advanceImapWatermark("17:1"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void disableImapClearsEndpointAndWatermarkAndIsIdempotent() {
    Integration integration = Integration.placeholder(
        IntegrationId.of("i1"), BotId.of("b1"), IntegrationType.SMTP);
    integration.connectSmtp(smtp());
    integration.enableImap(new Integration.ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL));
    integration.advanceImapWatermark("17:204");

    integration.disableImap();
    assertThat(integration.imapEndpoint()).isEmpty();
    assertThat(integration.imapCredentials()).isEmpty();
    assertThat(integration.imapWatermark()).isEmpty();
    assertThat(integration.smtpCredentials()).isPresent(); // sending untouched

    integration.disableImap(); // no-op, no throw
    assertThat(integration.imapEndpoint()).isEmpty();
  }
}
