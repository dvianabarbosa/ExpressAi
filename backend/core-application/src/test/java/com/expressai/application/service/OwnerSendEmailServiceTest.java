package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.policy.SendEmailGuardrail;
import com.expressai.application.port.in.SendOwnerEmailUseCase.Command;
import com.expressai.application.port.in.SendOwnerEmailUseCase.Result;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.RateLimitCounter;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.SmtpMailGateway.ReplyRefs;
import com.expressai.application.service.support.BotEmailSender;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.IntegrationId;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

class OwnerSendEmailServiceTest {

  private static final Instant NOW = Instant.parse("2026-08-29T10:00:00Z");
  private static final BotId BOT_ID = BotId.of("b-1");
  private static final UserId OWNER = UserId.of("u-1");

  private BotRepository bots;
  private RateLimitCounter rateLimits;
  private IntegrationRepository integrations;
  private MailGateway mail;
  private SmtpMailGateway smtpMail;
  private SendEmailGuardrail guardrail;
  private BotEmailSender emailSender;
  private OwnerSendEmailService service;
  private Bot bot;
  private Integration testTransport;

  @BeforeEach
  void setUp() {
    // Create mocks manually to avoid Mockito inline mock issues on Java 25.
    bots = Mockito.mock(BotRepository.class);
    rateLimits = Mockito.mock(RateLimitCounter.class);

    // Create BotEmailSender with real instance (not mocked) using mocked dependencies.
    integrations = Mockito.mock(IntegrationRepository.class);
    mail = Mockito.mock(MailGateway.class);
    smtpMail = Mockito.mock(SmtpMailGateway.class);
    GoogleOAuthClient googleOAuthClient = Mockito.mock(GoogleOAuthClient.class);
    Clock clock = Mockito.mock(Clock.class);
    // Mock clock.now() to return NOW so token expiry checks pass (no refresh will occur)
    when(clock.now()).thenReturn(NOW);
    emailSender = new BotEmailSender(integrations, mail, smtpMail, googleOAuthClient, clock);

    guardrail = new SendEmailGuardrail(rateLimits);
    testTransport = Integration.placeholder(
        IntegrationId.of("int-1"), BOT_ID, IntegrationType.GMAIL);
    // Enable the test transport so BotEmailSender.enabled() filter passes
    testTransport.connect(Integration.OAuthTokens.of(
        "test-access-token", "test-refresh-token", NOW.plusSeconds(3600)));
    service = new OwnerSendEmailService(bots, guardrail, emailSender);
    bot = Bot.create(BOT_ID, OWNER, "Ana", "personality", NOW.minusSeconds(86400));
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
  }

  @Test
  void sendsThroughTheBotTransportWithOwnerInitiatedGuardrail() {
    // owner-initiated skips allowlist; valid to + counter at 0 = allow
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(0L);
    // transportFor() calls integrations.findByBotId(); return the test transport in the list
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of(testTransport));

    Result result = service.send(new Command(OWNER, BOT_ID, "x@y.com", "Hola", "Cuerpo"));

    assertThat(result.sent()).isTrue();
    // Verify exact send arguments through the MailGateway boundary
    verify(mail).sendEmail(eq("test-access-token"), eq(Email.of("x@y.com")), eq("Hola"), eq("Cuerpo"));
  }

  @Test
  void guardrailDenialIsReturnedNotThrown() {
    // counter at 20 (cap reached) = deny with daily limit message
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(20L);
    // Even if transport is available, guardrail denial prevents send
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of(testTransport));

    Result result = service.send(new Command(OWNER, BOT_ID, "x@y.com", "s", "b"));

    assertThat(result.sent()).isFalse();
    assertThat(result.detail()).contains("Daily email limit");
  }

  @Test
  void missingTransportIsReturnedNotThrown() {
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(0L);
    // transportFor() returns empty when integrations list is empty or has no enabled GMAIL/SMTP
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of());

    Result result = service.send(new Command(OWNER, BOT_ID, "x@y.com", "s", "b"));

    assertThat(result.sent()).isFalse();
    assertThat(result.detail()).contains("integration");
  }

  @Test
  void successfulSmtpSendSurfacesTheMessageIdInResult() {
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(0L);
    Integration smtp = Integration.placeholder(IntegrationId.of("int-smtp"), BOT_ID, IntegrationType.SMTP);
    smtp.connectSmtp(new SmtpCredentials(
        "smtp.example.com", 587, "user@example.com", "secret",
        Email.of("from@example.com"), SmtpSecurity.STARTTLS));
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of(smtp));
    when(smtpMail.sendEmail(any(), eq(Email.of("x@y.com")), eq("Hola"), eq("Cuerpo"), any()))
        .thenReturn("<generated@example.com>");

    Result result = service.send(new Command(OWNER, BOT_ID, "x@y.com", "Hola", "Cuerpo"));

    assertThat(result.sent()).isTrue();
    assertThat(result.messageId()).isEqualTo("<generated@example.com>");
  }

  @Test
  void inReplyToAndReferencesFromCommandReachBotEmailSenderAsReplyRefs() {
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(0L);
    Integration smtp = Integration.placeholder(IntegrationId.of("int-smtp"), BOT_ID, IntegrationType.SMTP);
    SmtpCredentials creds = new SmtpCredentials(
        "smtp.example.com", 587, "user@example.com", "secret",
        Email.of("from@example.com"), SmtpSecurity.STARTTLS);
    smtp.connectSmtp(creds);
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of(smtp));
    when(smtpMail.sendEmail(any(), any(), any(), any(), any())).thenReturn("<generated@example.com>");

    service.send(new Command(
        OWNER, BOT_ID, "x@y.com", "Hola", "Cuerpo", "<orig@x>", "<root@x> <orig@x>"));

    verify(smtpMail).sendEmail(
        eq(creds), eq(Email.of("x@y.com")), eq("Hola"), eq("Cuerpo"),
        eq(new ReplyRefs("<orig@x>", "<root@x> <orig@x>")));
  }

  @Test
  void gmailSendSurfacesNoMessageIdInResult() {
    when(rateLimits.peekToday("send_email", BOT_ID.value())).thenReturn(0L);
    when(integrations.findByBotId(BOT_ID)).thenReturn(java.util.List.of(testTransport));

    Result result = service.send(new Command(OWNER, BOT_ID, "x@y.com", "Hola", "Cuerpo"));

    assertThat(result.sent()).isTrue();
    assertThat(result.messageId()).isNull();
  }

  @Test
  void nonOwnerIsRejected() {
    assertThatThrownBy(() -> service.send(
        new Command(UserId.of("u-intruder"), BOT_ID, "x@y.com", "s", "b")))
        .isInstanceOf(BotOwnershipException.class);
  }
}
