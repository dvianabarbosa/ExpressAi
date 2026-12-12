package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;

/** A paid call was refused because the bot's account has spent its monthly platform AI allowance
 *  and has no working own key for the provider (spec 2026-10-06-spend-cap §3, ai-provider-keys).
 *  Thrown by a gateway BEFORE the provider is called, so nothing was billed. */
public class SpendCapReachedException extends AiSpendRefusedException {

  private final AiProvider provider;

  public SpendCapReachedException(String botId) {
    this(botId, AiProvider.ANTHROPIC);
  }

  public SpendCapReachedException(String botId, AiProvider provider) {
    super("Monthly AI spend limit reached for the account of bot " + botId);
    this.provider = provider;
  }

  public AiProvider provider() {
    return provider;
  }
}
