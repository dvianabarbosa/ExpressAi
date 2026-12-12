package com.expressai.external.email;

import com.expressai.application.port.out.SpendAlertNotifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Operator spend alerts over the platform SMTP relay (the one verification mail uses). */
@Component
public class SmtpSpendAlertNotifier implements SpendAlertNotifier {

  private final JavaMailSender sender;
  private final String fromAddress;
  private final String to;

  public SmtpSpendAlertNotifier(
      JavaMailSender sender,
      @Value("${expressai.mail.from}") String fromAddress,
      @Value("${expressai.spend.alerts.to:}") String to) {
    this.sender = sender;
    this.fromAddress = fromAddress;
    this.to = to;
  }

  @Override
  public void send(String subject, String body) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(PlatformMail.requireFrom(fromAddress));
    message.setTo(to);
    message.setSubject(subject);
    message.setText(body);
    sender.send(message);
  }
}
