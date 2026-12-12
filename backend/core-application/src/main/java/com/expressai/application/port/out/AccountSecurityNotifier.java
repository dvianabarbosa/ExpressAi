package com.expressai.application.port.out;

/** Sends a plain-text security email (an admin phone linked or unlinked) to an account owner's
 *  login address over platform mail — never through the bot's own mail integration, so a
 *  compromised bot mailbox cannot swallow the warning. */
public interface AccountSecurityNotifier {

  void send(String to, String subject, String body);
}
