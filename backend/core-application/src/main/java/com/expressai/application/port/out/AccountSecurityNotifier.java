package com.expressai.application.port.out;

/** Platform mail for login-only confirmations and separate, token-free security alerts. */
public interface AccountSecurityNotifier {

  boolean available();

  void send(String to, String subject, String body);
}
