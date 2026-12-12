package com.expressai.application.spend;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;

/** The provider refused a key the owner tried to save. Nothing was saved. */
public class AiKeyRejectedException extends RuntimeException {

  private final AiProvider provider;
  private final AiKeyFailureReason reason;

  public AiKeyRejectedException(AiProvider provider, AiKeyFailureReason reason) {
    super(provider + " rejected the key: " + reason);
    this.provider = provider;
    this.reason = reason;
  }

  public AiProvider provider() {
    return provider;
  }

  public AiKeyFailureReason reason() {
    return reason;
  }
}
