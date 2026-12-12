package com.expressai.application.port.out;

/** Sends a plain-text operator email about platform spend. */
public interface SpendAlertNotifier {

  void send(String subject, String body);
}
