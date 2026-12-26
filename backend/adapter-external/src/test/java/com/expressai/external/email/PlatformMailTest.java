package com.expressai.external.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PlatformMailTest {

  @Test
  void aConfiguredSenderIsReturnedAsIs() {
    assertThat(PlatformMail.requireFrom("noreply@mail.example.org"))
        .isEqualTo("noreply@mail.example.org");
  }

  @Test
  void securityMailAvailabilityTracksTheConfiguredSender() {
    var sender = org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
    assertThat(new SmtpAccountSecurityNotifier(sender, "   ", "").available()).isFalse();
    assertThat(new SmtpAccountSecurityNotifier(sender, "noreply@example.org", "").available()).isTrue();
    org.mockito.Mockito.verifyNoInteractions(sender);
  }

  @Test
  void anUnsetSenderRefusesToSend() {
    assertThatThrownBy(() -> PlatformMail.requireFrom(""))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("MAIL_FROM");
    assertThatThrownBy(() -> PlatformMail.requireFrom("  "))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> PlatformMail.requireFrom(null))
        .isInstanceOf(IllegalStateException.class);
  }
}
