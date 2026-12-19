package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.function.Function;

/** Which key a paid call uses (spec ai-allowance). Every paid gateway asks here instead of holding
 *  a key of its own: a new paid gateway call must take its key from this port. The key is always
 *  the instance's own; no owner can supply one.
 *
 *  <p>The bot comes from the thread's {@link SpendAttribution}, which every entry point opens. */
public interface AiCredentials {

  /** The instance's key for the current call, once the spend guard admits it.
   *
   *  @throws AiSpendRefusedException {@link SpendCapReachedException} when the account's monthly
   *      allowance is used, or the instance has no key for {@code provider} */
  AiCredential resolve(AiProvider provider);

  /** The key for a call that continues one {@link #resolve} already admitted (a tool-summary
   *  turn, a retry): the same key, without the allowance check, so work that has started is never
   *  cut off half way. */
  AiCredential resolveContinuing(AiProvider provider);

  /** Always the platform key, for tests and gateways built without a spend guard. */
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
    };
  }

  /** {@link #platformOnly(Function)} with the same key for every provider. */
  static AiCredentials platformOnly(String platformKey) {
    return platformOnly(provider -> platformKey);
  }
}
