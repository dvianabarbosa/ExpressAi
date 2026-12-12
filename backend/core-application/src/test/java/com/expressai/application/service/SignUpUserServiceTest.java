package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.SignUpUserUseCase;
import com.expressai.application.port.in.SignUpUserUseCase.Command;
import com.expressai.application.port.in.SignUpUserUseCase.Result;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SignUpUserServiceTest {

  private static final Instant NOW = Instant.parse("2026-04-26T12:00:00Z");
  private static final Email EMAIL = Email.of("alice@example.com");

  @Mock private UserRepository users;
  @Mock private VerificationTokenRepository tokens;
  @Mock private PasswordHasher hasher;
  @Mock private TokenGenerator tokenGenerator;
  @Mock private EmailNotificationGateway notifications;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private SignUpUserUseCase service;

  @BeforeEach
  void setUp() {
    service = new SignUpUserService(
        users, tokens, hasher, tokenGenerator, notifications, ids, clock);
  }

  @Test
  void newUser_createsAccountHashesPasswordIssuesTokenAndSendsVerificationEmail() {
    when(clock.now()).thenReturn(NOW);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.empty());
    when(hasher.hash("longenoughpassword")).thenReturn("hashed");
    when(ids.newId()).thenReturn("user-1");
    when(tokenGenerator.generate()).thenReturn("verify-token");
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.signUp(new Command("alice@example.com", "longenoughpassword"));

    assertThat(result.verified()).isFalse();
    assertThat(result.userId()).isEqualTo(UserId.of("user-1"));

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(users).save(userCaptor.capture());
    User saved = userCaptor.getValue();
    assertThat(saved.id()).isEqualTo(UserId.of("user-1"));
    assertThat(saved.email()).isEqualTo(EMAIL);
    assertThat(saved.passwordHash()).contains("hashed");
    assertThat(saved.hasVerifiedEmail()).isFalse();

    ArgumentCaptor<VerificationToken> tokenCaptor =
        ArgumentCaptor.forClass(VerificationToken.class);
    verify(tokens).save(tokenCaptor.capture());
    VerificationToken issued = tokenCaptor.getValue();
    assertThat(issued.identifier()).isEqualTo(EMAIL);
    assertThat(issued.token()).isEqualTo("verify-token");
    assertThat(issued.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));

    verify(notifications).sendVerificationEmail(EMAIL, "verify-token");
  }

  @Test
  void existingGoogleUser_addsPasswordWithoutSendingEmail() {
    User googleUser = User.rehydrate(
        UserId.of("user-7"), EMAIL, "Alice", null, NOW.minusSeconds(86400), NOW.minusSeconds(86400),
        NOW.minusSeconds(86400));
    when(clock.now()).thenReturn(NOW);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(googleUser));
    when(hasher.hash("longenoughpassword")).thenReturn("hashed");
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    Result result = service.signUp(new Command("alice@example.com", "longenoughpassword"));

    assertThat(result.verified()).isTrue();
    assertThat(result.userId()).isEqualTo(UserId.of("user-7"));
    assertThat(googleUser.passwordHash()).contains("hashed");

    verify(users).save(googleUser);
    verifyNoInteractions(tokens, notifications, tokenGenerator, ids);
  }

  @Test
  void existingUserWithPassword_throwsEmailAlreadyRegistered() {
    User existing = User.rehydrate(
        UserId.of("user-9"), EMAIL, null, "alreadyHashed", NOW, NOW, NOW);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

    assertThatThrownBy(() ->
        service.signUp(new Command("alice@example.com", "longenoughpassword")))
        .isInstanceOf(EmailAlreadyRegisteredException.class);

    verify(users, never()).save(any());
    verifyNoInteractions(tokens, notifications, hasher);
  }

  @Test
  void rejectsPasswordShorterThanEightChars() {
    assertThatThrownBy(() ->
        service.signUp(new Command("alice@example.com", "short")))
        .isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(users, tokens, notifications, hasher, tokenGenerator);
  }

  @Test
  void rejectsInvalidEmailFormat() {
    assertThatThrownBy(() ->
        service.signUp(new Command("not-an-email", "longenoughpassword")))
        .isInstanceOf(IllegalArgumentException.class);

    verifyNoInteractions(users, tokens, notifications, hasher);
  }

  @Test
  void normalizesEmailBeforeLookupAndPersistence() {
    when(clock.now()).thenReturn(NOW);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.empty());
    when(hasher.hash(any())).thenReturn("hashed");
    when(ids.newId()).thenReturn("user-1");
    when(tokenGenerator.generate()).thenReturn("verify-token");
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    service.signUp(new Command("  Alice@Example.COM  ", "longenoughpassword"));

    verify(users).findByEmail(EMAIL);
    verify(notifications).sendVerificationEmail(eq(EMAIL), any());
  }

  @Test
  void verificationTokenExpiresAtTwentyFourHoursFromNow() {
    when(clock.now()).thenReturn(NOW);
    when(users.findByEmail(EMAIL)).thenReturn(Optional.empty());
    when(hasher.hash(any())).thenReturn("hashed");
    when(ids.newId()).thenReturn("user-1");
    when(tokenGenerator.generate()).thenReturn("t");
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    service.signUp(new Command("alice@example.com", "longenoughpassword"));

    ArgumentCaptor<VerificationToken> captor = ArgumentCaptor.forClass(VerificationToken.class);
    verify(tokens, times(1)).save(captor.capture());
    assertThat(captor.getValue().expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
  }
}
