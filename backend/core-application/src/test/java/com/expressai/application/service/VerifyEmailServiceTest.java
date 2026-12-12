package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.VerifyEmailUseCase;
import com.expressai.application.port.in.VerifyEmailUseCase.Command;
import com.expressai.application.port.in.VerifyEmailUseCase.Result;
import com.expressai.application.port.out.Clock;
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
class VerifyEmailServiceTest {

  @Mock UserRepository users;
  @Mock VerificationTokenRepository tokens;
  @Mock Clock clock;

  @InjectMocks VerifyEmailService service;

  @Test
  void verifiesUserAndDeletesTokenOnHit() {
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    Email email = Email.of("alice@example.com");
    when(clock.now()).thenReturn(now);
    when(tokens.findByEmailAndToken(email, "tok"))
        .thenReturn(Optional.of(VerificationToken.issue(email, "tok", now.plusSeconds(60))));
    User user = User.newSignup(UserId.of("u1"), email, now.minusSeconds(60));
    when(users.findByEmail(email)).thenReturn(Optional.of(user));

    Result result = ((VerifyEmailUseCase) service).verify(new Command("alice@example.com", "tok"));

    assertThat(result).isEqualTo(Result.VERIFIED);
    assertThat(user.hasVerifiedEmail()).isTrue();
    verify(users).save(user);
    verify(tokens).delete(email, "tok");
  }

  @Test
  void returnsInvalidTokenWhenNotFound() {
    when(tokens.findByEmailAndToken(any(), any())).thenReturn(Optional.empty());

    Result result = ((VerifyEmailUseCase) service).verify(new Command("a@b.com", "missing"));

    assertThat(result).isEqualTo(Result.INVALID_TOKEN);
    verify(users, never()).save(any());
  }

  @Test
  void returnsExpiredTokenAndRemovesItWhenStale() {
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    Email email = Email.of("alice@example.com");
    when(clock.now()).thenReturn(now);
    when(tokens.findByEmailAndToken(email, "stale"))
        .thenReturn(Optional.of(VerificationToken.issue(email, "stale", now.minusSeconds(60))));

    Result result = ((VerifyEmailUseCase) service).verify(new Command("alice@example.com", "stale"));

    assertThat(result).isEqualTo(Result.EXPIRED_TOKEN);
    verify(tokens).delete(email, "stale");
    verify(users, never()).save(any());
  }

  @Test
  void returnsAlreadyVerifiedWhenUserAlreadyVerified() {
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    Email email = Email.of("alice@example.com");
    when(clock.now()).thenReturn(now);
    when(tokens.findByEmailAndToken(email, "tok"))
        .thenReturn(Optional.of(VerificationToken.issue(email, "tok", now.plusSeconds(60))));
    User user = User.rehydrate(
        UserId.of("u1"), email, null, "$h", now.minusSeconds(120), now.minusSeconds(120), now.minusSeconds(60));
    when(users.findByEmail(email)).thenReturn(Optional.of(user));

    Result result = ((VerifyEmailUseCase) service).verify(new Command("alice@example.com", "tok"));

    assertThat(result).isEqualTo(Result.ALREADY_VERIFIED);
    verify(tokens).delete(email, "tok");
    verify(users, times(0)).save(any());
  }
}
