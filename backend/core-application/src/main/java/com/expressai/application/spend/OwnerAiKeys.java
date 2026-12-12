package com.expressai.application.spend;

import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.AccountAiKeyRepository.Key;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Finds the owner's own AI key for a bot, for the spend guard and for {@link AiCredentialsService}
 *  (spec ai-provider-keys, design D2).
 *
 *  <p>Two small caches, 60 s each: bot → account, and (account, provider) → stored key. The key
 *  cache holds the CIPHER TEXT and decrypts on use, so no plaintext key sits in a long-lived map.
 *  Saving, removing or marking a key failing calls {@link #evict} for that account in the same
 *  request, so a changed key takes effect on the next call. */
public final class OwnerAiKeys {

  static final Duration TTL = Duration.ofSeconds(60);

  private record Cached<T>(Instant at, T value) {}

  private final AccountAiKeyRepository repository;
  private final SecretCipher cipher;
  private final Clock clock;
  private final Map<String, Cached<Optional<String>>> accounts = new ConcurrentHashMap<>();
  private final Map<String, Cached<Optional<Key>>> keys = new ConcurrentHashMap<>();

  public OwnerAiKeys(AccountAiKeyRepository repository, SecretCipher cipher, Clock clock) {
    this.repository = Objects.requireNonNull(repository, "repository");
    this.cipher = Objects.requireNonNull(cipher, "cipher");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** The stored key of the bot's account for {@code provider}, ACTIVE or FAILING. May throw when
   *  the store cannot be read; callers decide whether to fail open. */
  public Optional<Key> find(String botId, AiProvider provider) {
    return accountOf(botId).flatMap(userId -> findForAccount(userId, provider));
  }

  /** The stored key of an account for {@code provider}. */
  public Optional<Key> findForAccount(String userId, AiProvider provider) {
    String cacheKey = userId + "|" + provider;
    Instant now = clock.now();
    Cached<Optional<Key>> hit = keys.get(cacheKey);
    if (hit != null && hit.at().plus(TTL).isAfter(now)) {
      return hit.value();
    }
    Optional<Key> fresh = repository.find(userId, provider);
    keys.put(cacheKey, new Cached<>(now, fresh));
    return fresh;
  }

  /** The plaintext key, decrypted only at the moment of use. */
  public String decrypt(Key key) {
    return cipher.decrypt(key.keyCipher());
  }

  /** The account that owns the bot. */
  public Optional<String> accountOf(String botId) {
    Instant now = clock.now();
    Cached<Optional<String>> hit = accounts.get(botId);
    if (hit != null && hit.at().plus(TTL).isAfter(now)) {
      return hit.value();
    }
    Optional<String> fresh = repository.ownerOfBot(botId);
    accounts.put(botId, new Cached<>(now, fresh));
    return fresh;
  }

  /** Marks the account's ACTIVE key failing and evicts the cache. True when it changed. */
  public boolean markFailing(String userId, AiProvider provider, AiKeyFailureReason reason) {
    boolean changed = repository.markFailing(userId, provider, reason, clock.now());
    evict(userId);
    return changed;
  }

  /** Failing keys whose owner has not been emailed yet. */
  public java.util.List<AccountAiKeyRepository.FailingKey> unnotifiedFailing() {
    return repository.unnotifiedFailing();
  }

  /** Claims the single "your key stopped working" email for a failing key. */
  public boolean claimFailingNotice(String userId, AiProvider provider) {
    return repository.claimFailingNotice(userId, provider, clock.now());
  }

  /** Forgets everything cached for the account. Called after every change to its keys. */
  public void evict(String userId) {
    String prefix = userId + "|";
    keys.keySet().removeIf(k -> k.startsWith(prefix));
  }
}
