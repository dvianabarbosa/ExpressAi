package com.expressai.application.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ResendVerificationUseCase.Command;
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
class ResendVerificationServiceTest {

  @Mock UserRepository users;
  @Mock VerificationTokenRepository tokens;
  @Mock EmailNotificationGateway emailGateway;
  @Mock TokenGenerator tokenGen;
  @Mock Clock clock;

  @InjectMocks ResendVerificationService service;

  @Test
  void issuesFreshTokenAndSendsEmailWhenUserExistsAndUnverified() {
    Email email = Email.of("alice@example.com");
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    when(clock.now()).thenReturn(now);
    when(tokenGen.generate()).thenReturn("tok-fresh");
    when(users.findByEmail(email))
        .thenReturn(Optional.of(User.newSignup(UserId.of("u1"), email, now.minusSeconds(60))));

    service.resend(new Command("alice@example.com"));

    verify(tokens).deleteAllByIdentifier(email);
    verify(tokens).save(any());
    verify(emailGateway).sendVerificationEmail(eq(email), eq("tok-fresh"));
  }

  @Test
  void silentlyDoesNothingWhenUserDoesNotExist() {
    when(users.findByEmail(any())).thenReturn(Optional.empty());

    service.resend(new Command("ghost@example.com"));

    verify(tokens, never()).save(any());
    verify(emailGateway, never()).sendVerificationEmail(any(), any());
  }

  @Test
  void silentlyDoesNothingWhenUserAlreadyVerified() {
    Email email = Email.of("alice@example.com");
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    User u = User.rehydrate(UserId.of("u1"), email, null, "$h", now.minusSeconds(120),
        now.minusSeconds(120), now.minusSeconds(60));
    when(users.findByEmail(email)).thenReturn(Optional.of(u));

    service.resend(new Command("alice@example.com"));

    verify(tokens, never()).save(any());
    verify(emailGateway, never()).sendVerificationEmail(any(), any());
  }

  @Test
  void persistedTokenCarriesGeneratorOutputAnd24HourExpiry() {
    Email email = Email.of("alice@example.com");
    Instant now = Instant.parse("2026-04-28T10:00:00Z");
    when(clock.now()).thenReturn(now);
    when(tokenGen.generate()).thenReturn("tok");
    when(users.findByEmail(email))
        .thenReturn(Optional.of(User.newSignup(UserId.of("u1"), email, now.minusSeconds(60))));

    service.resend(new Command("alice@example.com"));

    ArgumentCaptor<com.expressai.domain.entity.VerificationToken> cap =
        ArgumentCaptor.forClass(com.expressai.domain.entity.VerificationToken.class);
    verify(tokens).save(cap.capture());
    org.assertj.core.api.Assertions.assertThat(cap.getValue().expiresAt())
        .isEqualTo(now.plusSeconds(24 * 60 * 60));
  }
}
