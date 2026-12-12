package com.expressai.application.service;

import com.expressai.application.port.in.ResendVerificationUseCase;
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
public class ResendVerificationService implements ResendVerificationUseCase {

  private static final long VERIFICATION_TTL_SECONDS = 24L * 60 * 60;

  private final UserRepository users;
  private final VerificationTokenRepository tokens;
  private final EmailNotificationGateway emailGateway;
  private final TokenGenerator tokenGenerator;
  private final Clock clock;

  public ResendVerificationService(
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
  public void resend(Command command) {
    Email email = Email.of(command.email());
    Optional<User> user = users.findByEmail(email);
    if (user.isEmpty() || user.get().hasVerifiedEmail()) return;

    tokens.deleteAllByIdentifier(email);
    String tokenValue = tokenGenerator.generate();
    tokens.save(VerificationToken.issue(
        email, tokenValue, clock.now().plusSeconds(VERIFICATION_TTL_SECONDS)));
    emailGateway.sendVerificationEmail(email, tokenValue);
  }
}
