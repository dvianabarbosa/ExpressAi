package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;

/** The owner's own key for {@code provider} is marked failing, so the call is refused. The
 *  platform key is never used instead: a failing owner key behaves as if the allowance were
 *  spent. The message names the provider only, never a key. */
public class AiKeyUnavailableException extends AiSpendRefusedException {

  private final AiProvider provider;

  public AiKeyUnavailableException(AiProvider provider) {
    super("The account's own " + provider + " key is failing; no platform key is used instead");
    this.provider = provider;
  }

  public AiProvider provider() {
    return provider;
  }
}
