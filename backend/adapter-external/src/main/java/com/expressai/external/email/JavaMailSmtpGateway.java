package com.expressai.external.email;

import com.expressai.application.port.out.SmtpMailGateway;
import com.expressai.application.port.out.SmtpMailGateway.ReplyRefs;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.valuetype.Email;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Sends email via a per-bot SMTP account. Unlike {@link com.expressai.external.google.GmailMailGateway}
 * (one static OAuth transport) this builds a fresh {@link JavaMailSenderImpl} from the bot's stored
 * credentials on every call — there is no shared connection pool because each bot has its own server.
 */
@Component
public class JavaMailSmtpGateway implements SmtpMailGateway {

  private static final int CONNECT_TIMEOUT_MS = 10_000;
  private static final int READ_TIMEOUT_MS = 10_000;

  @Override
  public String sendEmail(
      SmtpCredentials credentials, Email to, String subject, String body, ReplyRefs refs) {
    JavaMailSenderImpl sender = senderFor(credentials);
    String domain = credentials.fromAddress().value().replaceAll(".*@", "");
    String messageId = "<" + java.util.UUID.randomUUID() + "@" + domain + ">";
    try {
      MimeMessage message = new MimeMessage(sender.getSession()) {
        @Override
        protected void updateMessageID() throws jakarta.mail.MessagingException {
          // JavaMail regenerates the Message-ID header in saveChanges() otherwise — pin ours.
          setHeader("Message-ID", messageId);
        }
      };
      MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(credentials.fromAddress().value());
      helper.setTo(to.value());
      helper.setSubject(subject);
      helper.setText(body, false);
      if (refs != null) {
        if (refs.inReplyTo() != null) message.setHeader("In-Reply-To", refs.inReplyTo());
        if (refs.references() != null) message.setHeader("References", refs.references());
      }
      sender.send(message);
      return messageId;
    } catch (jakarta.mail.MessagingException | MailException e) {
      throw new SmtpSendException("failed to send email via SMTP host " + credentials.host(), e);
    }
  }

  @Override
  public void verifyConnection(SmtpCredentials credentials) {
    JavaMailSenderImpl sender = senderFor(credentials);
    try {
      sender.testConnection();
    } catch (jakarta.mail.MessagingException e) {
      throw new SmtpSendException(
          "could not connect to SMTP host " + credentials.host() + ":" + credentials.port(), e);
    }
  }

  private static JavaMailSenderImpl senderFor(SmtpCredentials credentials) {
    JavaMailSenderImpl sender = new JavaMailSenderImpl();
    sender.setHost(credentials.host());
    sender.setPort(credentials.port());
    sender.setUsername(credentials.username());
    sender.setPassword(credentials.password());
    sender.setDefaultEncoding(StandardCharsets.UTF_8.name());

    Properties props = sender.getJavaMailProperties();
    boolean auth = credentials.password() != null && !credentials.password().isBlank();
    props.put("mail.smtp.auth", String.valueOf(auth));
    props.put("mail.smtp.connectiontimeout", String.valueOf(CONNECT_TIMEOUT_MS));
    props.put("mail.smtp.timeout", String.valueOf(READ_TIMEOUT_MS));
    props.put("mail.smtp.writetimeout", String.valueOf(READ_TIMEOUT_MS));

    if (credentials.security() == SmtpSecurity.STARTTLS) {
      props.put("mail.smtp.starttls.enable", "true");
      props.put("mail.smtp.starttls.required", "true");
    } else if (credentials.security() == SmtpSecurity.SSL) {
      props.put("mail.smtp.ssl.enable", "true");
      props.put("mail.smtp.socketFactory.port", String.valueOf(credentials.port()));
      props.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
    }
    return sender;
  }
}
