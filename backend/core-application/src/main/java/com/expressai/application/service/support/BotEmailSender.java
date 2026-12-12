package com.expressai.application.service.support;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.GoogleOAuthClient;
import com.expressai.application.port.out.IntegrationRepository;
import com.expressai.application.port.out.MailGateway;
import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.domain.entity.Integration;
import com.expressai.domain.enums.IntegrationType;
import com.expressai.domain.id.BotId;
import com.expressai.domain.valuetype.Email;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * A bot's outbound-email transport: an SMTP integration with its IMAP endpoint enabled wins
 * outright, because that account IS the bot's email identity — sending from anywhere else would
 * mean replies land in a mailbox reply detection never watches. Otherwise Gmail (OAuth, refreshed
 * and persisted when expired) wins, SMTP falls back — the transport order from before IMAP
 * reading existed. See {@link #transportFor}. Self-contained twin of the ingest service's private
 * emailIntegration/sendBotEmail/accessToken helpers — deliberately NOT extracted from that
 * 3300-line prod-critical class (plan 2a ruling: risk isolation over DRY; converge in 2b).
 */
@Component
public class BotEmailSender {

  private final IntegrationRepository integrations;
  private final MailGateway mail;
  private final SmtpMailGateway smtpMail;
  private final GoogleOAuthClient googleOAuthClient;
  private final Clock clock;

  public BotEmailSender(
      IntegrationRepository integrations,
      MailGateway mail,
      SmtpMailGateway smtpMail,
      GoogleOAuthClient googleOAuthClient,
      Clock clock) {
    this.integrations = Objects.requireNonNull(integrations);
    this.mail = Objects.requireNonNull(mail);
    this.smtpMail = Objects.requireNonNull(smtpMail);
    this.googleOAuthClient = Objects.requireNonNull(googleOAuthClient);
    this.clock = Objects.requireNonNull(clock);
  }

  /**
   * The enabled email transport for a bot. An SMTP integration with its IMAP endpoint enabled
   * wins outright — that account IS the bot's email identity, so we must send from the same
   * mailbox reply detection watches, or replies land in an inbox nobody reads. Otherwise Gmail
   * wins, SMTP falls back, matching the transport order before IMAP reading existed.
   */
  public Optional<Integration> transportFor(BotId botId) {
    List<Integration> all = integrations.findByBotId(botId);
    Optional<Integration> smtp = enabled(all, IntegrationType.SMTP);
    if (smtp.isPresent() && smtp.get().imapEndpoint().isPresent()) {
      return smtp;
    }
    return enabled(all, IntegrationType.GMAIL).or(() -> smtp);
  }

  /** What Google and the mailbox give the assistant right now. */
  public GoogleTools googleToolsFor(BotId botId) {
    return GoogleTools.of(integrations.findByBotId(botId));
  }

  /** The SMTP integration when its inbox reading is enabled — the read transport. */
  public Optional<Integration> imapTransportFor(BotId botId) {
    return enabled(integrations.findByBotId(botId), IntegrationType.SMTP)
        .filter(i -> i.imapCredentials().isPresent());
  }

  /**
   * @param refs In-Reply-To/References headers for threading a reply; {@code null} for a fresh
   *     message. Only meaningful for SMTP — passing a non-null {@code refs} for a Gmail send is
   *     a programming error (reply threading requires IMAP, and an IMAP-enabled account always
   *     wins transport selection, so this path is unreachable by design).
   * @return the sent message's Message-ID when sent via SMTP; empty when sent via Gmail.
   */
  public Optional<String> send(
      Integration integration, Email to, String subject, String body, SmtpMailGateway.ReplyRefs refs) {
    if (integration.type() == IntegrationType.SMTP) {
      String messageId = smtpMail.sendEmail(integration.smtpCredentials().orElseThrow(), to, subject, body, refs);
      return Optional.of(messageId);
    }
    if (refs != null) {
      throw new IllegalStateException(
          "reply threading requires the SMTP/IMAP transport — Gmail cannot carry ReplyRefs");
    }
    mail.sendEmail(accessToken(integration), to, subject, body);
    return Optional.empty();
  }

  private String accessToken(Integration integration) {
    Integration.OAuthTokens tokens = integration.tokens().orElseThrow();
    if (tokens.isExpiredAt(clock.now())) {
      Integration.OAuthTokens refreshed = googleOAuthClient.refresh(tokens);
      integration.connect(refreshed);
      integrations.save(integration);
      return refreshed.accessToken();
    }
    return tokens.accessToken();
  }

  private static Optional<Integration> enabled(List<Integration> all, IntegrationType type) {
    return all.stream().filter(i -> i.type() == type && i.isEnabled()).findFirst();
  }
}
