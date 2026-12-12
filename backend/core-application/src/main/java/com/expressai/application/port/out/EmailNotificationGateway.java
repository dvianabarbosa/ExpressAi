package com.expressai.application.port.out;

import com.expressai.domain.valuetype.Email;

/** Transactional email (verification, password reset). Distinct from {@link MailGateway} which
 * sends on behalf of the bot owner via OAuth. */
public interface EmailNotificationGateway {

  void sendVerificationEmail(Email to, String token);

  void sendPasswordResetEmail(Email to, String token);
}
