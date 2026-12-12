package com.expressai.application.spend;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.function.Function;

/** Which key a paid call uses (spec ai-provider-keys, design D2). Every paid gateway asks here
 *  instead of holding a key of its own: a new paid gateway call must take its key from this port.
 *
 *  <p>The bot comes from the thread's {@link SpendAttribution}, which every entry point opens. */
public interface AiCredentials {

  /** The key for the current call: the owner's when they have an ACTIVE one for {@code provider},
   *  else the platform key once the spend guard admits the call.
   *
   *  @throws AiSpendRefusedException {@link AiKeyUnavailableException} when the owner's key is
   *      failing (never a platform fallback), {@link SpendCapReachedException} when the platform
   *      allowance is used */
  AiCredential resolve(AiProvider provider);

  /** The key for a call that continues one {@link #resolve} already admitted (a tool-summary
   *  turn, a retry): the same owner-or-platform choice, without the allowance check, so work that
   *  has started is never cut off half way. A failing owner key still throws. */
  AiCredential resolveContinuing(AiProvider provider);

  /** Marks the current bot's account key for {@code provider} as failing, after the provider
   *  refused it. Does nothing for a platform key or an unattributed call. */
  void markFailing(AiProvider provider, AiKeyFailureReason reason);

  /** Always the platform key, for tests and gateways built without owner keys. */
  static AiCredentials platformOnly(Function<AiProvider, String> platformKeys) {
    return new AiCredentials() {
      @Override
      public AiCredential resolve(AiProvider provider) {
        return new AiCredential(platformKeys.apply(provider), PaidBy.PLATFORM);
      }

      @Override
      public AiCredential resolveContinuing(AiProvider provider) {
        return resolve(provider);
      }

      @Override
      public void markFailing(AiProvider provider, AiKeyFailureReason reason) {}
    };
  }

  /** {@link #platformOnly(Function)} with the same key for every provider. */
  static AiCredentials platformOnly(String platformKey) {
    return platformOnly(provider -> platformKey);
  }
}
