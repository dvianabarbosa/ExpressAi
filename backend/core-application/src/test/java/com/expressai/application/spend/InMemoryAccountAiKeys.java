package com.expressai.application.spend;

import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/** In-memory {@link AccountAiKeyRepository} and a reversible fake cipher for the spend tests. The
 *  "cipher text" is {@code v1:} plus the reversed key, so a test can tell the two apart. */
final class InMemoryAccountAiKeys implements AccountAiKeyRepository {

  static final SecretCipher CIPHER = new SecretCipher() {
    @Override
    public String encrypt(String plaintext) {
      return "v1:" + new StringBuilder(plaintext).reverse();
    }

    @Override
    public String decrypt(String ciphertext) {
      return new StringBuilder(ciphertext.substring(3)).reverse().toString();
    }
  };

  /** bot id → account id. */
  final Map<String, String> botOwners = new HashMap<>();
  final AtomicInteger findCalls = new AtomicInteger();
  boolean failReads;
  private final Map<String, Key> rows = new HashMap<>();

  @Override
  public Optional<Key> find(String userId, AiProvider provider) {
    findCalls.incrementAndGet();
    if (failReads) {
      throw new IllegalStateException("db down");
    }
    return Optional.ofNullable(rows.get(userId + "|" + provider));
  }

  @Override
  public List<KeyInfo> list(String userId) {
    return rows.values().stream().filter(k -> k.userId().equals(userId))
        .map(k -> new KeyInfo(k.provider(), k.status(), k.last4(), k.failingReason(),
            k.verifiedAt()))
        .toList();
  }

  @Override
  public void save(String userId, AiProvider provider, String apiKey, Instant now) {
    rows.put(userId + "|" + provider, new Key(userId, provider, CIPHER.encrypt(apiKey),
        apiKey.substring(Math.max(0, apiKey.length() - 4)), AiKeyStatus.ACTIVE, now, null, null));
  }

  @Override
  public boolean delete(String userId, AiProvider provider) {
    return rows.remove(userId + "|" + provider) != null;
  }

  @Override
  public boolean markFailing(String userId, AiProvider provider, AiKeyFailureReason reason,
      Instant now) {
    Key key = rows.get(userId + "|" + provider);
    if (key == null || key.status() != AiKeyStatus.ACTIVE) {
      return false;
    }
    rows.put(userId + "|" + provider, new Key(userId, provider, key.keyCipher(), key.last4(),
        AiKeyStatus.FAILING, key.verifiedAt(), now, reason));
    return true;
  }

  /** Keys whose "stopped working" email was already claimed. */
  final java.util.Set<String> noticeClaimed = new java.util.HashSet<>();

  @Override
  public List<FailingKey> unnotifiedFailing() {
    return rows.values().stream()
        .filter(k -> k.status() == AiKeyStatus.FAILING
            && !noticeClaimed.contains(k.userId() + "|" + k.provider()))
        .map(k -> new FailingKey(k.userId(), k.provider(), k.failingReason()))
        .toList();
  }

  @Override
  public boolean claimFailingNotice(String userId, AiProvider provider, Instant at) {
    Key key = rows.get(userId + "|" + provider);
    return key != null && key.status() == AiKeyStatus.FAILING
        && noticeClaimed.add(userId + "|" + provider);
  }

  @Override
  public Optional<String> ownerOfBot(String botId) {
    return Optional.ofNullable(botOwners.get(botId));
  }
}
