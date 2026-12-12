package com.expressai.application.port.out;

/** Sends a plain-text email to an account owner about their own AI spend. */
public interface OwnerSpendNotifier {

  void send(String to, String subject, String body);
}
