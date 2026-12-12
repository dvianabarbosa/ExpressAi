package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;

/** The provider could not be reached while testing a key, so nothing was saved. */
public class AiKeyTestUnavailableException extends RuntimeException {

  private final AiProvider provider;

  public AiKeyTestUnavailableException(AiProvider provider) {
    super(provider + " could not be reached to test the key");
    this.provider = provider;
  }

  public AiProvider provider() {
    return provider;
  }
}
