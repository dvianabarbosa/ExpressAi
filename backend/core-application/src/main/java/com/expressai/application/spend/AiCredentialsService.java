package com.expressai.application.spend;

import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Resolves the key for each paid call (spec ai-allowance): admit the call against the account's
 *  allowance when a bot is attributed, then hand out the instance's key. An instance with no key
 *  for the provider (blank) has no AI to spend, so an attributed call is refused exactly as for an
 *  account past its allowance, before any provider request; never a request with an empty key. */
public final class AiCredentialsService implements AiCredentials {

  private final SpendGuard guard;
  private final Function<AiProvider, String> platformKeys;

  public AiCredentialsService(SpendGuard guard, Function<AiProvider, String> platformKeys) {
    this.guard = Objects.requireNonNull(guard, "guard");
    this.platformKeys = Objects.requireNonNull(platformKeys, "platformKeys");
  }

  @Override
  public AiCredential resolve(AiProvider provider) {
    return resolve(provider, true);
  }

  @Override
  public AiCredential resolveContinuing(AiProvider provider) {
    return resolve(provider, false);
  }

  private AiCredential resolve(AiProvider provider, boolean admit) {
    Optional<String> botId = SpendAttribution.currentBotId();
    String key = platformKeys.apply(provider);
    if (botId.isEmpty()) {
      return new AiCredential(key, PaidBy.PLATFORM);
    }
    if (admit) {
      guard.admitCurrent();
    }
    if (key == null || key.isBlank()) {
      throw new SpendCapReachedException(botId.get(), provider);
    }
    return new AiCredential(key, PaidBy.PLATFORM);
  }
}
