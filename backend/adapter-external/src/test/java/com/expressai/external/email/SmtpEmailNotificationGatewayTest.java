package com.expressai.external.email;

import static org.assertj.core.api.Assertions.assertThat;

import com.expressai.domain.valuetype.Email;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class SmtpEmailNotificationGatewayTest {

  @RegisterExtension
  static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP);

  private SmtpEmailNotificationGateway gateway() {
    JavaMailSenderImpl sender = new JavaMailSenderImpl();
    sender.setHost(ServerSetupTest.SMTP.getBindAddress());
    sender.setPort(ServerSetupTest.SMTP.getPort());
    return new SmtpEmailNotificationGateway(sender, "noreply@expressai.test", "https://app.expressai.test");
  }

  @Test
  void verificationEmailIncludesTokenLinkAndIsAddressedToRecipient() throws Exception {
    gateway().sendVerificationEmail(Email.of("alice@example.com"), "tok-verify-123");

    MimeMessage[] received = greenMail.getReceivedMessages();
    assertThat(received).hasSize(1);
    MimeMessage message = received[0];
    assertThat(message.getAllRecipients()).extracting(Object::toString)
        .containsExactly("alice@example.com");
    assertThat(message.getFrom()).extracting(Object::toString)
        .containsExactly("noreply@expressai.test");
    assertThat(message.getSubject()).containsIgnoringCase("verify");
    String body = GreenMailUtil.getBody(message);
    assertThat(body).contains("https://app.expressai.test/verify?token=tok-verify-123");
  }

  @Test
  void passwordResetEmailIncludesResetLink() throws Exception {
    gateway().sendPasswordResetEmail(Email.of("bob@example.com"), "tok-reset-456");

    MimeMessage[] received = greenMail.getReceivedMessages();
    assertThat(received).hasSize(1);
    MimeMessage message = received[0];
    assertThat(message.getAllRecipients()).extracting(Object::toString)
        .containsExactly("bob@example.com");
    assertThat(message.getSubject()).containsIgnoringCase("reset");
    String body = GreenMailUtil.getBody(message);
    assertThat(body).contains("https://app.expressai.test/reset-password?token=tok-reset-456");
  }
}
