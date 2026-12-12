package com.expressai.application.service;

import com.expressai.application.port.in.SignUpUserUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.EmailNotificationGateway;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.PasswordHasher;
import com.expressai.application.port.out.TokenGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.exception.EmailAlreadyRegisteredException;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class SignUpUserService implements SignUpUserUseCase {

  private static final int MIN_PASSWORD_LENGTH = 8;
  private static final Duration VERIFICATION_TOKEN_TTL = Duration.ofHours(24);

  private final UserRepository users;
  private final VerificationTokenRepository tokens;
  private final PasswordHasher hasher;
  private final TokenGenerator tokenGenerator;
  private final EmailNotificationGateway notifications;
  private final IdGenerator ids;
  private final Clock clock;

  public SignUpUserService(
      UserRepository users,
      VerificationTokenRepository tokens,
      PasswordHasher hasher,
      TokenGenerator tokenGenerator,
      EmailNotificationGateway notifications,
      IdGenerator ids,
      Clock clock) {
    this.users = Objects.requireNonNull(users, "users");
    this.tokens = Objects.requireNonNull(tokens, "tokens");
    this.hasher = Objects.requireNonNull(hasher, "hasher");
    this.tokenGenerator = Objects.requireNonNull(tokenGenerator, "tokenGenerator");
    this.notifications = Objects.requireNonNull(notifications, "notifications");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public Result signUp(Command command) {
    if (command.password().length() < MIN_PASSWORD_LENGTH) {
      throw new IllegalArgumentException(
          "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
    }
    Email email = Email.of(command.email());

    Optional<User> existing = users.findByEmail(email);
    if (existing.isPresent() && existing.get().hasPassword()) {
      throw new EmailAlreadyRegisteredException(email);
    }

    String hashed = hasher.hash(command.password());

    if (existing.isPresent()) {
      User user = existing.get();
      Instant now = clock.now();
      user.setPasswordHash(hashed, now);
      users.save(user);
      return new Result(user.id(), true);
    }

    Instant now = clock.now();
    User user = User.newSignup(UserId.of(ids.newId()), email, now);
    user.setPasswordHash(hashed, now);
    users.save(user);

    String token = tokenGenerator.generate();
    Instant expiresAt = now.plus(VERIFICATION_TOKEN_TTL);
    tokens.save(VerificationToken.issue(email, token, expiresAt));
    notifications.sendVerificationEmail(email, token);

    return new Result(user.id(), false);
  }
}
