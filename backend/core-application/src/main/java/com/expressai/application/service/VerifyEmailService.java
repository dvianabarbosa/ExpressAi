package com.expressai.application.service;

import com.expressai.application.port.in.VerifyEmailUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class VerifyEmailService implements VerifyEmailUseCase {

  private final UserRepository users;
  private final VerificationTokenRepository tokens;
  private final Clock clock;

  public VerifyEmailService(
      UserRepository users, VerificationTokenRepository tokens, Clock clock) {
    this.users = users;
    this.tokens = tokens;
    this.clock = clock;
  }

  @Override
  public Result verify(Command command) {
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
    tokens.delete(email, command.token());
    if (user.isEmpty()) {
      return Result.INVALID_TOKEN;
    }
    User u = user.get();
    if (u.hasVerifiedEmail()) {
      return Result.ALREADY_VERIFIED;
    }
    u.verifyEmail(clock.now());
    users.save(u);
    return Result.VERIFIED;
  }
}
