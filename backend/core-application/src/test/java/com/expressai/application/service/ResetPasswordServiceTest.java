package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ResetPasswordUseCase.Command;
import com.expressai.application.port.in.ResetPasswordUseCase.Result;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.PasswordHasher;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.entity.VerificationToken;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResetPasswordServiceTest {

  @Mock UserRepository users;
  @Mock VerificationTokenRepository tokens;
  @Mock PasswordHasher hasher;
  @Mock Clock clock;

  @InjectMocks ResetPasswordService service;

  @Test
  void appliesNewPasswordVerifiesEmailAndDeletesToken() {
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    Email email = Email.of("alice@example.com");
    when(clock.now()).thenReturn(now);
    when(hasher.hash("new-password!")).thenReturn("$bcrypt-new");
    when(tokens.findByEmailAndToken(email, "tok"))
        .thenReturn(Optional.of(VerificationToken.issue(email, "tok", now.plusSeconds(60))));
    User u = User.rehydrate(
        UserId.of("u1"), email, null, "$bcrypt-old",
        null, now.minusSeconds(120), now.minusSeconds(60));
    when(users.findByEmail(email)).thenReturn(Optional.of(u));

    Result result = service.reset(new Command("alice@example.com", "tok", "new-password!"));

    assertThat(result).isEqualTo(Result.OK);
    assertThat(u.passwordHash()).hasValue("$bcrypt-new");
    assertThat(u.hasVerifiedEmail()).isTrue();
    verify(users).save(u);
    verify(tokens).delete(email, "tok");
  }

  @Test
  void returnsInvalidTokenWhenLookupFails() {
    when(tokens.findByEmailAndToken(any(), any())).thenReturn(Optional.empty());

    Result result = service.reset(new Command("a@b.com", "missing", "x"));

    assertThat(result).isEqualTo(Result.INVALID_TOKEN);
    verify(users, never()).save(any());
  }

  @Test
  void returnsExpiredTokenAndCleansUpWhenStale() {
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    Email email = Email.of("alice@example.com");
    when(clock.now()).thenReturn(now);
    when(tokens.findByEmailAndToken(email, "stale"))
        .thenReturn(Optional.of(VerificationToken.issue(email, "stale", now.minusSeconds(60))));

    Result result = service.reset(new Command("alice@example.com", "stale", "newpw"));

    assertThat(result).isEqualTo(Result.EXPIRED_TOKEN);
    verify(tokens).delete(email, "stale");
    verify(users, never()).save(any());
  }
}
