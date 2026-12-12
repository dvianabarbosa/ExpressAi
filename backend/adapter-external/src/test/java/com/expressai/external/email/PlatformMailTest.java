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
