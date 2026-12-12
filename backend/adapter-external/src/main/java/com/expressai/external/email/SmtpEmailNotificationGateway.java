package com.expressai.external.email;

import com.expressai.application.port.out.EmailNotificationGateway;
import com.expressai.domain.valuetype.Email;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpEmailNotificationGateway implements EmailNotificationGateway {

  private final JavaMailSender sender;
  private final String fromAddress;
  private final String appBaseUrl;

  public SmtpEmailNotificationGateway(
      JavaMailSender sender,
      @Value("${expressai.mail.from}") String fromAddress,
      @Value("${expressai.app.base-url}") String appBaseUrl) {
    this.sender = sender;
    this.fromAddress = fromAddress;
    this.appBaseUrl = stripTrailingSlash(appBaseUrl);
  }

  @Override
  public void sendVerificationEmail(Email to, String token) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(PlatformMail.requireFrom(fromAddress));
    message.setTo(to.value());
    message.setSubject("Verify your ExpressAi account");
    message.setText(
        "Welcome to ExpressAi.\n\n"
            + "Please confirm your email by clicking the link below:\n"
            + appBaseUrl + "/verify?token=" + token + "\n\n"
            + "If you did not request this, you can safely ignore this email.");
    sender.send(message);
  }

  @Override
  public void sendPasswordResetEmail(Email to, String token) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(PlatformMail.requireFrom(fromAddress));
    message.setTo(to.value());
    message.setSubject("Reset your ExpressAi password");
    message.setText(
        "We received a request to reset your password.\n\n"
            + "If this was you, click the link below to choose a new password:\n"
            + appBaseUrl + "/reset-password?token=" + token + "\n\n"
            + "If you did not request this, you can safely ignore this email.");
    sender.send(message);
  }

  private static String stripTrailingSlash(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
