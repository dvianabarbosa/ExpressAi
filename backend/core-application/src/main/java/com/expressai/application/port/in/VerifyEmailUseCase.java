package com.expressai.application.port.in;

import java.util.Objects;

/** Marks a user as email-verified by consuming a previously-issued verification token. */
public interface VerifyEmailUseCase {

  Result verify(Command command);

  record Command(String email, String token) {

    public Command {
      Objects.requireNonNull(email, "email");
      Objects.requireNonNull(token, "token");
    }
  }

  enum Result {
    VERIFIED,
    ALREADY_VERIFIED,
    INVALID_TOKEN,
    EXPIRED_TOKEN
  }
}
