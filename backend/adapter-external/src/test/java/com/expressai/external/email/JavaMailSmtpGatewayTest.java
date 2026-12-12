package com.expressai.external.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.application.port.out.SmtpMailGateway.ReplyRefs;
import com.expressai.application.port.out.SmtpMailGateway.SmtpSendException;
import com.expressai.domain.entity.Integration.SmtpCredentials;
import com.expressai.domain.entity.Integration.SmtpSecurity;
import com.expressai.domain.valuetype.Email;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class JavaMailSmtpGatewayTest {

  @RegisterExtension
  static GreenMailExtension greenMail =
      new GreenMailExtension(ServerSetupTest.SMTP).withConfiguration(
          com.icegreen.greenmail.configuration.GreenMailConfiguration.aConfig()
              .withUser("bot@example.com", "s3cr3t"));

  private final JavaMailSmtpGateway gateway = new JavaMailSmtpGateway();

  private SmtpCredentials credentials() {
    return new SmtpCredentials(
        ServerSetupTest.SMTP.getBindAddress(),
        ServerSetupTest.SMTP.getPort(),
        "bot@example.com",
        "s3cr3t",
        Email.of("bot@example.com"),
        SmtpSecurity.NONE);
  }

  @Test
  void sendsEmailWithSubjectBodyAndFrom() throws Exception {
    gateway.sendEmail(credentials(), Email.of("alice@example.com"), "Hello", "Body text ✅", null);

    MimeMessage[] received = greenMail.getReceivedMessages();
    assertThat(received).hasSize(1);
    MimeMessage message = received[0];
    assertThat(message.getAllRecipients()).extracting(Object::toString)
        .containsExactly("alice@example.com");
    assertThat(message.getFrom()).extracting(Object::toString)
        .containsExactly("bot@example.com");
    assertThat(message.getSubject()).isEqualTo("Hello");
    assertThat(GreenMailUtil.getBody(message)).contains("Body text");
  }

  @Test
  void returnsThePinnedMessageIdAndStampsItOnTheSentMessage() throws Exception {
    String messageId = gateway.sendEmail(
        credentials(), Email.of("alice@example.com"), "Hello", "Body text", null);

    assertThat(messageId).matches("<[^@]+@example\\.com>");
    MimeMessage[] received = greenMail.getReceivedMessages();
    assertThat(received).hasSize(1);
    assertThat(received[0].getMessageID()).isEqualTo(messageId);
  }

  @Test
  void replyHeadersAreSetWhenRefsGiven() throws Exception {
    ReplyRefs refs = new ReplyRefs("<orig@x>", "<root@x> <orig@x>");

    gateway.sendEmail(credentials(), Email.of("alice@example.com"), "Re: Hello", "Body text", refs);

    MimeMessage message = greenMail.getReceivedMessages()[0];
    assertThat(message.getHeader("In-Reply-To", null)).isEqualTo("<orig@x>");
    assertThat(message.getHeader("References", null)).isEqualTo("<root@x> <orig@x>");
  }

  @Test
  void noReplyHeadersWhenRefsIsNull() throws Exception {
    gateway.sendEmail(credentials(), Email.of("alice@example.com"), "Hello", "Body text", null);

    MimeMessage message = greenMail.getReceivedMessages()[0];
    assertThat(message.getHeader("In-Reply-To")).isNull();
    assertThat(message.getHeader("References")).isNull();
  }

  @Test
  void verifyConnectionSucceedsWithValidCredentials() {
    gateway.verifyConnection(credentials());
  }

  @Test
  void verifyConnectionFailsForUnreachableServer() {
    // Port 1 is reserved and never listening — connecting fails fast.
    SmtpCredentials bad = new SmtpCredentials(
        "127.0.0.1", 1, "bot@example.com", "s3cr3t", Email.of("bot@example.com"),
        SmtpSecurity.NONE);

    assertThatThrownBy(() -> gateway.verifyConnection(bad))
        .isInstanceOf(SmtpSendException.class);
  }
}
