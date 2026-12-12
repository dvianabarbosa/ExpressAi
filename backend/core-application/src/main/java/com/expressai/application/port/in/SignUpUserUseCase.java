package com.expressai.application.port.in;

import com.expressai.domain.id.UserId;
import java.util.Objects;

/** Credentials-based signup. Mirrors the three-branch logic of the MVP signup endpoint:
 *  brand-new user, existing OAuth user adding a password, or duplicate credentials. */
public interface SignUpUserUseCase {

  Result signUp(Command command);

  record Command(String email, String password) {

    public Command {
      Objects.requireNonNull(email, "email");
      Objects.requireNonNull(password, "password");
    }
  }

  /** {@code verified} mirrors the MVP API: {@code true} when the existing OAuth user just added
   *  a password (already verified via Google), {@code false} for a brand-new user that still
   *  needs to click the verification link. */
  record Result(UserId userId, boolean verified) {}
}
