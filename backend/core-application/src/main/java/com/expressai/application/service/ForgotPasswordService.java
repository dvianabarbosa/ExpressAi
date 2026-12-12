package com.expressai.application.service;

import com.expressai.application.port.in.ForgotPasswordUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.EmailNotificationGateway;
import com.expressai.application.port.out.TokenGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.valuetype.Email;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ForgotPasswordService implements ForgotPasswordUseCase {

  private static final long RESET_TTL_SECONDS = 60L * 60;

  private final UserRepository users;
  private final VerificationTokenRepository tokens;
  private final EmailNotificationGateway emailGateway;
  private final TokenGenerator tokenGenerator;
  private final Clock clock;

  public ForgotPasswordService(
      UserRepository users,
      VerificationTokenRepository tokens,
      EmailNotificationGateway emailGateway,
      TokenGenerator tokenGenerator,
      Clock clock) {
    this.users = users;
    this.tokens = tokens;
    this.emailGateway = emailGateway;
    this.tokenGenerator = tokenGenerator;
    this.clock = clock;
  }

  @Override
  public void requestReset(Command command) {
    Email email = Email.of(command.email());
    Optional<User> user = users.findByEmail(email);
    if (user.isEmpty() || !user.get().hasPassword()) return;

    tokens.deleteAllByIdentifier(email);
    String tokenValue = tokenGenerator.generate();
    tokens.save(VerificationToken.issue(
        email, tokenValue, clock.now().plusSeconds(RESET_TTL_SECONDS)));
    emailGateway.sendPasswordResetEmail(email, tokenValue);
  }
}
