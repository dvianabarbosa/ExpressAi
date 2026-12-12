package com.expressai.application.port.in;

import java.util.Objects;

/** Issues a password-reset token for an account with credentials. Email-enumeration-safe:
 *  always returns successfully even when the email is unknown. */
public interface ForgotPasswordUseCase {

  void requestReset(Command command);

  record Command(String email) {

    public Command {
      Objects.requireNonNull(email, "email");
    }
  }
}
