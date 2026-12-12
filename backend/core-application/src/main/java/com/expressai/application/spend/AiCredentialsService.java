package com.expressai.application.spend;

import com.expressai.application.port.out.AccountAiKeyRepository.Key;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import com.expressai.domain.enums.PaidBy;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Resolves the key for each paid call (spec ai-provider-keys, design D2):
 *  <ol>
 *    <li>no attributed bot: the platform key, as before;</li>
 *    <li>the account has an ACTIVE key for the provider: the owner's key;</li>
 *    <li>the account has a FAILING key: {@link AiKeyUnavailableException}, never the platform
 *        key;</li>
 *    <li>no key: the platform key, once the guard admits the call. An instance with no platform
 *        key for the provider (blank) has no allowance to spend, so the call is refused exactly
 *        as for an account past its allowance.</li>
 *  </ol>
 *  A store that cannot be read fails open to the platform key, like the guard. */
public final class AiCredentialsService implements AiCredentials {

  private static final Logger log = System.getLogger(AiCredentialsService.class.getName());

  private final OwnerAiKeys ownerKeys;
  private final SpendGuard guard;
  private final Function<AiProvider, String> platformKeys;

  public AiCredentialsService(OwnerAiKeys ownerKeys, SpendGuard guard,
      Function<AiProvider, String> platformKeys) {
    this.ownerKeys = Objects.requireNonNull(ownerKeys, "ownerKeys");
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
    if (botId.isEmpty()) {
      return platform(provider);
    }
    Optional<Key> stored;
    try {
      stored = ownerKeys.find(botId.get(), provider);
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[ai-keys] key lookup failed for bot " + botId.get()
          + ", using the platform key: " + ex.getClass().getSimpleName());
      if (admit) {
        guard.admitCurrent();
      }
      return platformForBot(botId.get(), provider);
    }
    if (stored.isPresent()) {
      if (stored.get().status() == AiKeyStatus.ACTIVE) {
        return new AiCredential(ownerKeys.decrypt(stored.get()), PaidBy.OWNER);
      }
      throw new AiKeyUnavailableException(provider);
    }
    if (admit) {
      guard.admitCurrent();
    }
    return platformForBot(botId.get(), provider);
  }

  @Override
  public void markFailing(AiProvider provider, AiKeyFailureReason reason) {
    Optional<String> botId = SpendAttribution.currentBotId();
    if (botId.isEmpty()) {
      return;
    }
    try {
      ownerKeys.accountOf(botId.get())
          .ifPresent(userId -> ownerKeys.markFailing(userId, provider, reason));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[ai-keys] could not mark the " + provider + " key of bot "
          + botId.get() + " failing: " + ex.getClass().getSimpleName());
    }
  }

  /** The platform key for a call made on behalf of an account that has none of its own. A blank
   *  platform key means this instance offers no platform AI, so the account is in the same
   *  position as one past its allowance: refused before any provider call, never a request sent
   *  with an empty key. */
  private AiCredential platformForBot(String botId, AiProvider provider) {
    String key = platformKeys.apply(provider);
    if (key == null || key.isBlank()) {
      throw new SpendCapReachedException(botId, provider);
    }
    return new AiCredential(key, PaidBy.PLATFORM);
  }

  private AiCredential platform(AiProvider provider) {
    return new AiCredential(platformKeys.apply(provider), PaidBy.PLATFORM);
  }
}
