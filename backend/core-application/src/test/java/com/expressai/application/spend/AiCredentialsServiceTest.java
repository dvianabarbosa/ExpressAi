package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AiCredentialsServiceTest {

  private static final String PLATFORM_KEY = "sk-ant-platform-key";

  private final Set<String> capped = new HashSet<>();
  private final SpendGuard guard = capped::contains;
  private final AiCredentialsService credentials = new AiCredentialsService(guard,
      provider -> provider == AiProvider.GEMINI ? "" : PLATFORM_KEY + "-" + provider);

  @Test
  void anUnattributedCallUsesThePlatformKeyWithoutAdmission() {
    AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);

    assertThat(credential.apiKey()).isEqualTo(PLATFORM_KEY + "-ANTHROPIC");
    assertThat(credential.paidBy()).isEqualTo(PaidBy.PLATFORM);
  }

  @Test
  void anAttributedCallIsAdmittedThenUsesThePlatformKey() {
    try (var s = SpendAttribution.forBot("b1")) {
      AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);

      assertThat(credential.apiKey()).isEqualTo(PLATFORM_KEY + "-ANTHROPIC");
      assertThat(credential.paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
  }

  @Test
  void anAttributedCallOverTheAllowanceIsRefused() {
    capped.add("b1");

    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> credentials.resolve(AiProvider.ANTHROPIC))
          .isInstanceOf(SpendCapReachedException.class);
    }
  }

  @Test
  void aContinuingCallSkipsTheAllowanceCheck() {
    capped.add("b1");

    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolveContinuing(AiProvider.ANTHROPIC).paidBy())
          .isEqualTo(PaidBy.PLATFORM);
    }
  }

  @Test
  void aBlankPlatformKeyRefusesAnAttributedCallBeforeAnyRequest() {
    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> credentials.resolve(AiProvider.GEMINI))
          .isInstanceOfSatisfying(SpendCapReachedException.class,
              e -> assertThat(e.provider()).isEqualTo(AiProvider.GEMINI));
      assertThatThrownBy(() -> credentials.resolveContinuing(AiProvider.GEMINI))
          .isInstanceOf(SpendCapReachedException.class);
    }
  }

  @Test
  void theCredentialNeverPrintsItsKey() {
    assertThat(credentials.resolve(AiProvider.ANTHROPIC).toString())
        .doesNotContain(PLATFORM_KEY);
  }
}
