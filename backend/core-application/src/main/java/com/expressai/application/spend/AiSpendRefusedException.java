package com.expressai.application.spend;

/** A paid AI call was refused BEFORE the provider was called, so nothing was billed. The parent of
 *  the two reasons: {@link SpendCapReachedException} (the platform allowance is used) and
 *  {@link AiKeyUnavailableException} (the owner's own key is failing). Every refusal point catches
 *  this one type and behaves the same for both (spec ai-provider-keys). */
public abstract class AiSpendRefusedException extends RuntimeException {

  protected AiSpendRefusedException(String message) {
    super(message);
  }

  /** The provider whose allowance or key refused the call. */
  public abstract com.expressai.domain.enums.AiProvider provider();
}
