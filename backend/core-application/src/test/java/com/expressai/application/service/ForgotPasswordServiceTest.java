package com.expressai.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ForgotPasswordUseCase.Command;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.EmailNotificationGateway;
import com.expressai.application.port.out.TokenGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.application.port.out.VerificationTokenRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ForgotPasswordServiceTest {

  @Mock UserRepository users;
  @Mock VerificationTokenRepository tokens;
  @Mock EmailNotificationGateway emailGateway;
  @Mock TokenGenerator tokenGen;
  @Mock Clock clock;

  @InjectMocks ForgotPasswordService service;

  @Test
  void issuesResetTokenAndSendsEmailForUserWithPassword() {
    Email email = Email.of("alice@example.com");
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    when(clock.now()).thenReturn(now);
    when(tokenGen.generate()).thenReturn("reset-tok");
    User u = User.rehydrate(
        UserId.of("u1"), email, null, "$bcrypt-hash",
        null, now.minusSeconds(120), now.minusSeconds(60));
    when(users.findByEmail(email)).thenReturn(Optional.of(u));

    service.requestReset(new Command("alice@example.com"));

    verify(tokens).deleteAllByIdentifier(email);

    ArgumentCaptor<com.expressai.domain.entity.VerificationToken> cap =
        ArgumentCaptor.forClass(com.expressai.domain.entity.VerificationToken.class);
    verify(tokens).save(cap.capture());
    org.assertj.core.api.Assertions.assertThat(cap.getValue().expiresAt())
        .isEqualTo(now.plusSeconds(60 * 60));
    verify(emailGateway).sendPasswordResetEmail(eq(email), eq("reset-tok"));
  }

  @Test
  void silentlyDoesNothingForUnknownEmail() {
    when(users.findByEmail(any())).thenReturn(Optional.empty());

    service.requestReset(new Command("ghost@example.com"));

    verify(tokens, never()).save(any());
    verify(emailGateway, never()).sendPasswordResetEmail(any(), any());
  }

  @Test
  void silentlyDoesNothingForOAuthOnlyUserWithoutPassword() {
    Email email = Email.of("alice@example.com");
    User u = User.newSignup(UserId.of("u1"), email, Instant.parse("2026-04-28T10:00:00Z"));
    when(users.findByEmail(email)).thenReturn(Optional.of(u));

    service.requestReset(new Command("alice@example.com"));

    verify(tokens, never()).save(any());
    verify(emailGateway, never()).sendPasswordResetEmail(any(), any());
  }
}
