package com.expressai.application.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.SmtpMailGateway.ReplyRefs;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.ImapEndpoint;
import com.expressai.domain.entity.Integration.OAuthTokens;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BotEmailSenderTest {

  private static final Instant NOW = Instant.parse("2026-08-29T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");

  @Mock private IntegrationRepository integrations;
  @Mock private MailGateway mail;
  @Mock private SmtpMailGateway smtpMail;
  @Mock private GoogleOAuthClient googleOAuthClient;
  @Mock private Clock clock;

  private BotEmailSender sender;

  @BeforeEach
  void setUp() {
    sender = new BotEmailSender(integrations, mail, smtpMail, googleOAuthClient, clock);
  }

  private static Integration gmailIntegration(String id, OAuthTokens tokens) {
    Integration gmail = Integration.placeholder(IntegrationId.of(id), BOT_ID, IntegrationType.GMAIL);
    gmail.connect(tokens);
    return gmail;
  }

  private static Integration smtpIntegration(String id, SmtpCredentials creds) {
    Integration smtp = Integration.placeholder(IntegrationId.of(id), BOT_ID, IntegrationType.SMTP);
    smtp.connectSmtp(creds);
    return smtp;
  }

  private static SmtpCredentials creds() {
    return new SmtpCredentials(
        "smtp.example.com", 587, "user@example.com", "secret",
        Email.of("from@example.com"), SmtpSecurity.STARTTLS);
  }

  @Test
  void gmailWinsOverSmtpWithoutImapWhenBothEnabled() {
    Integration gmail = gmailIntegration("int-gmail", OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    Integration smtp = smtpIntegration("int-smtp", creds());
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(smtp, gmail));

    Optional<Integration> result = sender.transportFor(BOT_ID);

    assertThat(result).contains(gmail);
  }

  @Test
  void smtpWinsOverGmailWhenItsImapEndpointIsEnabled() {
    Integration gmail = gmailIntegration("int-gmail", OAuthTokens.of("acc", "ref", NOW.plusSeconds(3600)));
    Integration smtp = smtpIntegration("int-smtp", creds());
    smtp.enableImap(new ImapEndpoint("imap.example.com", 993, SmtpSecurity.SSL));
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(gmail, smtp));

    Optional<Integration> result = sender.transportFor(BOT_ID);

    assertThat(result).contains(smtp);
  }

  @Test
  void smtpIsTheFallbackWhenNoGmail() {
    Integration smtp = smtpIntegration("int-smtp", creds());
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(smtp));

    Optional<Integration> result = sender.transportFor(BOT_ID);

    assertThat(result).contains(smtp);
  }

  @Test
  void emptyWhenNeitherEnabled() {
    Integration gmail = Integration.placeholder(
        IntegrationId.of("int-gmail"), BOT_ID, IntegrationType.GMAIL);
    Integration smtp = Integration.placeholder(
        IntegrationId.of("int-smtp"), BOT_ID, IntegrationType.SMTP);
    when(integrations.findByBotId(BOT_ID)).thenReturn(List.of(gmail, smtp));

    Optional<Integration> result = sender.transportFor(BOT_ID);

    assertThat(result).isEmpty();
  }

  @Test
  void smtpSendGoesThroughSmtpGatewayAndReturnsItsMessageId() {
    SmtpCredentials creds = creds();
    Integration smtp = smtpIntegration("int-smtp", creds);
    Email to = Email.of("to@example.com");
    when(smtpMail.sendEmail(creds, to, "Subject", "Body", null)).thenReturn("<abc@example.com>");

    Optional<String> messageId = sender.send(smtp, to, "Subject", "Body", null);

    assertThat(messageId).contains("<abc@example.com>");
    verify(smtpMail).sendEmail(creds, to, "Subject", "Body", null);
    verify(mail, never()).sendEmail(any(), any(), any(), any());
  }

  @Test
  void smtpSendPassesReplyRefsThrough() {
    SmtpCredentials creds = creds();
    Integration smtp = smtpIntegration("int-smtp", creds);
    Email to = Email.of("to@example.com");
    ReplyRefs refs = new ReplyRefs("<orig@x>", "<root@x> <orig@x>");
    when(smtpMail.sendEmail(creds, to, "Subject", "Body", refs)).thenReturn("<abc@example.com>");

    sender.send(smtp, to, "Subject", "Body", refs);

    verify(smtpMail).sendEmail(creds, to, "Subject", "Body", refs);
  }

  @Test
  void gmailSendReturnsEmptyMessageId() {
    Integration gmail = gmailIntegration(
        "int-gmail", OAuthTokens.of("acc-fresh", "ref-fresh", NOW.plusSeconds(3600)));
    Email to = Email.of("to@example.com");
    when(clock.now()).thenReturn(NOW);

    Optional<String> messageId = sender.send(gmail, to, "Subject", "Body", null);

    assertThat(messageId).isEmpty();
  }

  @Test
  void gmailSendWithNonNullRefsThrowsBecauseItIsUnreachableByDesign() {
    Integration gmail = gmailIntegration(
        "int-gmail", OAuthTokens.of("acc-fresh", "ref-fresh", NOW.plusSeconds(3600)));
    Email to = Email.of("to@example.com");
    ReplyRefs refs = new ReplyRefs("<orig@x>", null);

    assertThatThrownBy(() -> sender.send(gmail, to, "Subject", "Body", refs))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void freshGmailTokenIsUsedWithoutRefresh() {
    Integration gmail = gmailIntegration(
        "int-gmail", OAuthTokens.of("acc-fresh", "ref-fresh", NOW.plusSeconds(3600)));
    Email to = Email.of("to@example.com");
    when(clock.now()).thenReturn(NOW);

    sender.send(gmail, to, "Subject", "Body", null);

    verify(mail).sendEmail(eq("acc-fresh"), eq(to), eq("Subject"), eq("Body"));
    verify(googleOAuthClient, never()).refresh(any());
  }

  @Test
  void expiredGmailTokenIsRefreshedAndPersistedBeforeSending() {
    Integration gmail = gmailIntegration(
        "int-gmail", OAuthTokens.of("acc-old", "ref-old", NOW.minusSeconds(5)));
    Email to = Email.of("to@example.com");
    when(clock.now()).thenReturn(NOW);
    when(googleOAuthClient.refresh(any()))
        .thenReturn(OAuthTokens.of("acc-new", "ref-new", NOW.plusSeconds(3600)));

    sender.send(gmail, to, "Subject", "Body", null);

    verify(integrations).save(gmail);
    verify(mail).sendEmail(eq("acc-new"), eq(to), eq("Subject"), eq("Body"));
  }
}
