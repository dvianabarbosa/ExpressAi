package com.expressai.application.service;

import com.expressai.application.port.in.ProvisionBackendUserUseCase;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ProvisionBackendUserService implements ProvisionBackendUserUseCase {

  private final UserRepository users;
  private final IdGenerator ids;
  private final Clock clock;

  public ProvisionBackendUserService(UserRepository users, IdGenerator ids, Clock clock) {
    this.users = Objects.requireNonNull(users, "users");
    this.ids = Objects.requireNonNull(ids, "ids");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public User ensureExists(Email email) {
    return users.findByEmail(email).orElseGet(() -> create(email));
  }

  private User create(Email email) {
    Instant now = clock.now();
    User user = User.newSignup(UserId.of(ids.newId()), email, now);
    // The frontend only proxies requests for users it has already authenticated, so the backend
    // mirror is treated as verified.
    user.verifyEmail(now);
    try {
      return users.save(user);
    } catch (RuntimeException e) {
      // Lost a create race against a concurrent first request (unique email) — re-read the winner.
      return users.findByEmail(email).orElseThrow(() -> e);
    }
  }
}
