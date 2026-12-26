package com.expressai.external.email;

import com.expressai.application.port.out.AccountSecurityNotifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Admin-link security emails over the platform SMTP relay. Replies go to the operator inbox so
 *  "this wasn't me" lands with a human. */
@Component
public class SmtpAccountSecurityNotifier implements AccountSecurityNotifier {

  private final JavaMailSender sender;
  private final String fromAddress;
  private final String replyTo;

  public SmtpAccountSecurityNotifier(
      JavaMailSender sender,
      @Value("${expressai.mail.from}") String fromAddress,
      @Value("${expressai.spend.alerts.to:}") String replyTo) {
    this.sender = sender;
    this.fromAddress = fromAddress;
    this.replyTo = replyTo;
  }

  @Override
  public boolean available() {
    return fromAddress != null && !fromAddress.isBlank();
  }

  @Override
  public void send(String to, String subject, String body) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(PlatformMail.requireFrom(fromAddress));
    if (!replyTo.isBlank()) {
      message.setReplyTo(replyTo);
    }
    message.setTo(to);
    message.setSubject(subject);
    message.setText(body);
    sender.send(message);
  }
}
