package com.expressai.external.email;

import com.expressai.application.port.out.OwnerAssistantNotifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpOwnerAssistantNotifier implements OwnerAssistantNotifier {

  private final JavaMailSender sender;
  private final String fromAddress;

  public SmtpOwnerAssistantNotifier(
      JavaMailSender sender, @Value("${expressai.mail.from}") String fromAddress) {
    this.sender = sender;
    this.fromAddress = fromAddress;
  }

  @Override
  public void send(String to, String subject, String body) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(PlatformMail.requireFrom(fromAddress));
    message.setTo(to);
    message.setSubject(subject);
    message.setText(body);
    sender.send(message);
  }
}
