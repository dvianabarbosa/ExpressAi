package com.expressai.application.port.in;

import java.util.Objects;

/** Applies a new password using a previously-issued reset token. Side-effect: the user's email
 *  is also marked verified, mirroring MVP behavior (a successful reset proves email control). */
public interface ResetPasswordUseCase {

  Result reset(Command command);

  record Command(String email, String token, String newPassword) {

    public Command {
      Objects.requireNonNull(email, "email");
      Objects.requireNonNull(token, "token");
      Objects.requireNonNull(newPassword, "newPassword");
    }
  }

  enum Result {
    OK,
    INVALID_TOKEN,
    EXPIRED_TOKEN
  }
}
