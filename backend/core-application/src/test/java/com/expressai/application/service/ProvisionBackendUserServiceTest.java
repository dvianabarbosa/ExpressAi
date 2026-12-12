package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.application.port.out.UserRepository;
import com.expressai.domain.entity.User;
import com.expressai.domain.id.UserId;
import com.expressai.domain.valuetype.Email;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProvisionBackendUserServiceTest {

  private static final Instant NOW = Instant.parse("2026-06-29T10:00:00Z");

  @Mock private UserRepository users;
  @Mock private IdGenerator ids;
  @Mock private Clock clock;

  private ProvisionBackendUserService service() {
    return new ProvisionBackendUserService(users, ids, clock);
  }

  @Test
  void returnsExistingUserWithoutCreating() {
    Email email = Email.of("existing@example.com");
    User existing = User.rehydrate(UserId.of("u-1"), email, null, null, NOW, NOW, NOW);
    when(users.findByEmail(email)).thenReturn(Optional.of(existing));

    User result = service().ensureExists(email);

    assertThat(result).isSameAs(existing);
    verify(users, never()).save(any());
  }

  @Test
  void createsVerifiedBackendUserWhenMissing() {
    Email email = Email.of("new@example.com");
    when(users.findByEmail(email)).thenReturn(Optional.empty());
    when(clock.now()).thenReturn(NOW);
    when(ids.newId()).thenReturn("u-new");
    when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

    User result = service().ensureExists(email);

    assertThat(result.id()).isEqualTo(UserId.of("u-new"));
    assertThat(result.email()).isEqualTo(email);
    assertThat(result.hasVerifiedEmail()).isTrue();
    verify(users).save(any(User.class));
  }
}
