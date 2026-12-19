package com.expressai.application.spend;

/** A paid AI call was refused BEFORE the provider was called, so nothing was billed. The parent of
 *  {@link SpendCapReachedException} (the account's monthly allowance is used). Every refusal point
 *  catches this one type (spec ai-allowance). */
public abstract class AiSpendRefusedException extends RuntimeException {

  protected AiSpendRefusedException(String message) {
    super(message);
  }

  /** The provider whose allowance refused the call. */
  public abstract com.expressai.domain.enums.AiProvider provider();
}
