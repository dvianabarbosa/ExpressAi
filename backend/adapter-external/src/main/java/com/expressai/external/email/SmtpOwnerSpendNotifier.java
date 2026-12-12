package com.expressai.external.email;

import com.expressai.application.port.out.OwnerSpendNotifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Spend-cap emails to an account owner over the platform SMTP relay. Replies go to the operator
 *  inbox so "I need more" lands with a human. */
@Component
public class SmtpOwnerSpendNotifier implements OwnerSpendNotifier {

  private final JavaMailSender sender;
  private final String fromAddress;
  private final String replyTo;

  public SmtpOwnerSpendNotifier(
      JavaMailSender sender,
      @Value("${expressai.mail.from}") String fromAddress,
      @Value("${expressai.spend.alerts.to:}") String replyTo) {
    this.sender = sender;
    this.fromAddress = fromAddress;
    this.replyTo = replyTo;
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
