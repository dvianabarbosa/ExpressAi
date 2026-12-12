package com.expressai.application.service;

import com.expressai.application.port.in.ResetPasswordUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.PasswordHasher;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ResetPasswordService implements ResetPasswordUseCase {

  private final UserRepository users;
  private final VerificationTokenRepository tokens;
  private final PasswordHasher hasher;
  private final Clock clock;

  public ResetPasswordService(
      UserRepository users,
      VerificationTokenRepository tokens,
      PasswordHasher hasher,
      Clock clock) {
    this.users = users;
    this.tokens = tokens;
    this.hasher = hasher;
    this.clock = clock;
  }

  @Override
  public Result reset(Command command) {
    Email email = Email.of(command.email());
    Optional<VerificationToken> stored = tokens.findByEmailAndToken(email, command.token());
    if (stored.isEmpty()) {
      return Result.INVALID_TOKEN;
    }
    VerificationToken token = stored.get();
    if (token.isExpiredAt(clock.now())) {
      tokens.delete(email, command.token());
      return Result.EXPIRED_TOKEN;
    }
    Optional<User> user = users.findByEmail(email);
    if (user.isEmpty()) {
      tokens.delete(email, command.token());
      return Result.INVALID_TOKEN;
    }
    User u = user.get();
    u.setPasswordHash(hasher.hash(command.newPassword()), clock.now());
    if (!u.hasVerifiedEmail()) {
      u.verifyEmail(clock.now());
    }
    users.save(u);
    tokens.delete(email, command.token());
    return Result.OK;
  }
}
