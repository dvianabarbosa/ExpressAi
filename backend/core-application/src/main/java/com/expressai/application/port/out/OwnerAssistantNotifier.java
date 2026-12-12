package com.expressai.application.port.out;

/** The assistant reaching its owner by email, from the platform's own mail. */
public interface OwnerAssistantNotifier {

  void send(String to, String subject, String body);
}
