package com.expressai.application.spend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AiCredentialsServiceTest {

  private static final String OWNER_KEY = "sk-ant-owner-key-WXYZ";
  private static final String PLATFORM_KEY = "sk-ant-platform-key";

  private Instant now = Instant.parse("2026-12-11T10:00:00Z");
  private final InMemoryAccountAiKeys keys = new InMemoryAccountAiKeys();
  private final OwnerAiKeys ownerKeys =
      new OwnerAiKeys(keys, InMemoryAccountAiKeys.CIPHER, () -> now);
  private final Set<String> capped = new HashSet<>();
  private final SpendGuard guard = capped::contains;
  private final AiCredentialsService credentials =
      new AiCredentialsService(ownerKeys, guard, provider -> PLATFORM_KEY + "-" + provider);

  private void bot(String botId, String userId) {
    keys.botOwners.put(botId, userId);
  }

  @Test
  void anUnattributedCallUsesThePlatformKey() {
    AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);

    assertThat(credential.apiKey()).isEqualTo(PLATFORM_KEY + "-ANTHROPIC");
    assertThat(credential.paidBy()).isEqualTo(PaidBy.PLATFORM);
  }

  @Test
  void anActiveOwnKeyIsUsedAndPaidByTheOwner() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      AiCredential credential = credentials.resolve(AiProvider.ANTHROPIC);

      assertThat(credential.apiKey()).isEqualTo(OWNER_KEY);
      assertThat(credential.paidBy()).isEqualTo(PaidBy.OWNER);
    }
  }

  @Test
  void aContinuingCallSkipsTheAllowanceCheckButStillThrowsForAFailingOwnKey() {
    bot("b1", "u1");
    capped.add("b1");

    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> credentials.resolve(AiProvider.ANTHROPIC))
          .isInstanceOf(SpendCapReachedException.class);
      assertThat(credentials.resolveContinuing(AiProvider.ANTHROPIC).paidBy())
          .isEqualTo(PaidBy.PLATFORM);
    }

    keys.save("u1", AiProvider.OPENAI, OWNER_KEY, now);
    keys.markFailing("u1", AiProvider.OPENAI, AiKeyFailureReason.INVALID_KEY, now);
    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> credentials.resolveContinuing(AiProvider.OPENAI))
          .isInstanceOf(AiKeyUnavailableException.class);
    }
  }

  @Test
  void anOwnKeyIsNotRefusedByAUsedAllowance() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);
    capped.add("b1");

    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.OWNER);
    }
  }

  @Test
  void aFailingOwnKeyNeverFallsBackToThePlatformKey() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);
    keys.markFailing("u1", AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> credentials.resolve(AiProvider.ANTHROPIC))
          .isInstanceOf(AiKeyUnavailableException.class)
          .isInstanceOf(AiSpendRefusedException.class)
          .hasMessageNotContaining(OWNER_KEY)
          .hasMessageNotContaining(PLATFORM_KEY);
    }
  }

  @Test
  void noKeyUsesThePlatformKeyOnlyWhileTheAllowanceLasts() {
    bot("b1", "u1");
    bot("b2", "u2");
    capped.add("b2");

    try (var s = SpendAttribution.forBot("b1")) {
      AiCredential credential = credentials.resolve(AiProvider.OPENAI);

      assertThat(credential.apiKey()).isEqualTo(PLATFORM_KEY + "-OPENAI");
      assertThat(credential.paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
    try (var s = SpendAttribution.forBot("b2")) {
      assertThatThrownBy(() -> credentials.resolve(AiProvider.OPENAI))
          .isInstanceOf(SpendCapReachedException.class)
          .isInstanceOf(AiSpendRefusedException.class);
    }
  }

  @Test
  void theKeyIsPerProviderAndPerAccount() {
    bot("b1", "u1");
    bot("b2", "u2");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.OWNER);
      assertThat(credentials.resolve(AiProvider.GEMINI).paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
    try (var s = SpendAttribution.forBot("b2")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
  }

  @Test
  void twoAssistantsOfOneAccountShareTheKey() {
    bot("b1", "u1");
    bot("b2", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).apiKey()).isEqualTo(OWNER_KEY);
    }
    try (var s = SpendAttribution.forBot("b2")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).apiKey()).isEqualTo(OWNER_KEY);
    }
  }

  @Test
  void theLookupIsCachedForAMinuteThenReRead() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      credentials.resolve(AiProvider.ANTHROPIC);
      credentials.resolve(AiProvider.ANTHROPIC);
      assertThat(keys.findCalls).hasValue(1);

      now = now.plus(Duration.ofSeconds(61));
      credentials.resolve(AiProvider.ANTHROPIC);
      assertThat(keys.findCalls).hasValue(2);
    }
  }

  @Test
  void theCacheHoldsCipherTextNotThePlaintextKey() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    var stored = ownerKeys.find("b1", AiProvider.ANTHROPIC).orElseThrow();

    assertThat(stored.keyCipher()).startsWith("v1:").doesNotContain(OWNER_KEY);
    assertThat(ownerKeys.decrypt(stored)).isEqualTo(OWNER_KEY);
  }

  @Test
  void savingAKeyIsEvictedSoItWorksOnTheNextCall() {
    bot("b1", "u1");
    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.PLATFORM);

      keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);
      // Still inside the 60 s window: without eviction the old answer would stand.
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.PLATFORM);
      ownerKeys.evict("u1");

      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.OWNER);
    }
  }

  @Test
  void removingAKeyIsEvictedSoThePlatformKeyReturnsOnTheNextCall() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);
    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.OWNER);

      keys.delete("u1", AiProvider.ANTHROPIC);
      ownerKeys.evict("u1");

      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
  }

  @Test
  void markingAKeyFailingTakesEffectOnTheNextCall() {
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);
    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.OWNER);

      credentials.markFailing(AiProvider.ANTHROPIC, AiKeyFailureReason.NO_CREDIT);

      assertThatThrownBy(() -> credentials.resolve(AiProvider.ANTHROPIC))
          .isInstanceOf(AiKeyUnavailableException.class);
    }
    assertThat(keys.list("u1")).singleElement().satisfies(info -> {
      assertThat(info.status()).isEqualTo(AiKeyStatus.FAILING);
      assertThat(info.failingReason()).isEqualTo(AiKeyFailureReason.NO_CREDIT);
    });
  }

  @Test
  void markingFailingWithoutABotOrAKeyChangesNothing() {
    credentials.markFailing(AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY);
    bot("b1", "u1");
    try (var s = SpendAttribution.forBot("b1")) {
      credentials.markFailing(AiProvider.ANTHROPIC, AiKeyFailureReason.INVALID_KEY);
    }

    assertThat(keys.list("u1")).isEmpty();
  }

  @Test
  void anUnreadableKeyStoreFailsOpenToThePlatformKey() {
    bot("b1", "u1");
    keys.failReads = true;

    try (var s = SpendAttribution.forBot("b1")) {
      assertThat(credentials.resolve(AiProvider.ANTHROPIC).paidBy()).isEqualTo(PaidBy.PLATFORM);
    }
  }

  @Test
  void aCredentialNeverPrintsItsKey() {
    assertThat(new AiCredential(OWNER_KEY, PaidBy.OWNER).toString())
        .doesNotContain(OWNER_KEY).contains("OWNER");
  }

  /** An instance with no platform AI key (a self-hosted install) treats an owner without an own
   *  key exactly like one past the allowance: refused before any provider call. */
  @Test
  void aBlankPlatformKeyRefusesAnOwnerWithoutAKeyLikeAUsedAllowance() {
    AiCredentialsService noPlatformKeys =
        new AiCredentialsService(ownerKeys, guard, provider -> provider == AiProvider.OPENAI ? "" : null);
    bot("b1", "u1");

    try (var s = SpendAttribution.forBot("b1")) {
      assertThatThrownBy(() -> noPlatformKeys.resolve(AiProvider.ANTHROPIC))
          .isInstanceOf(SpendCapReachedException.class)
          .isInstanceOf(AiSpendRefusedException.class)
          .satisfies(e -> assertThat(((AiSpendRefusedException) e).provider())
              .isEqualTo(AiProvider.ANTHROPIC));
      assertThatThrownBy(() -> noPlatformKeys.resolve(AiProvider.OPENAI))
          .isInstanceOf(SpendCapReachedException.class);
      // A call that continues work already started is refused too: there is no key to continue on.
      assertThatThrownBy(() -> noPlatformKeys.resolveContinuing(AiProvider.ANTHROPIC))
          .isInstanceOf(SpendCapReachedException.class);
    }
  }

  @Test
  void aBlankPlatformKeyStillLetsAnOwnerWithAnOwnKeyThrough() {
    AiCredentialsService noPlatformKeys =
        new AiCredentialsService(ownerKeys, guard, provider -> "");
    bot("b1", "u1");
    keys.save("u1", AiProvider.ANTHROPIC, OWNER_KEY, now);

    try (var s = SpendAttribution.forBot("b1")) {
      AiCredential credential = noPlatformKeys.resolve(AiProvider.ANTHROPIC);

      assertThat(credential.apiKey()).isEqualTo(OWNER_KEY);
      assertThat(credential.paidBy()).isEqualTo(PaidBy.OWNER);
      // Another provider the owner has no key for is still refused.
      assertThatThrownBy(() -> noPlatformKeys.resolve(AiProvider.GEMINI))
          .isInstanceOf(SpendCapReachedException.class);
    }
  }
}
