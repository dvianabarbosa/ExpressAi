package com.expressai.application.port.in;

/** Signing up from the landing page with a phone: everything else happens in the chat. */
public interface ManagerStartUseCase {
  /** SENT also answers for a phone that is linked, blocked or already written to: the page must
   *  not tell a visitor which numbers are customers. */
  enum Result { SENT, WAITING, FAILED }

  boolean available();
  /** @param visitor whoever asks, only to bound how often */
  Result start(String phone, String visitor);
  /** An account opened in the chat can sign in on the website without an invitation. */
  boolean hasAccount(String email);
}
