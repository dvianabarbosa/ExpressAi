package com.expressai.application.port.in;

import java.util.Objects;

/** Re-issues a verification email for an unverified account. Always returns the same result
 *  regardless of whether the email exists, to prevent enumeration. */
public interface ResendVerificationUseCase {

  void resend(Command command);

  record Command(String email) {

    public Command {
      Objects.requireNonNull(email, "email");
    }
  }
}
