package com.expressai.application.port.out;

import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The owner's own AI provider keys, one per (account, provider) (spec ai-provider-keys).
 *
 *  <p>{@link #save} encrypts through {@link SecretCipher} and keeps only the last four characters
 *  in plain text. {@link #find} hands back the CIPHER TEXT, so a cache above it never holds a
 *  plaintext key; the caller decrypts on use. */
public interface AccountAiKeyRepository {

  /** One stored key. {@code keyCipher} is the {@code v1:} cipher text; {@link #toString} never
   *  prints it. */
  record Key(String userId, AiProvider provider, String keyCipher, String last4,
      AiKeyStatus status, Instant verifiedAt, Instant failingSince,
      AiKeyFailureReason failingReason) {

    @Override
    public String toString() {
      return "Key[" + provider + ", " + status + ", ****" + last4 + "]";
    }
  }

  /** What the owner may see of a key: never the key itself. */
  record KeyInfo(AiProvider provider, AiKeyStatus status, String last4,
      AiKeyFailureReason failingReason, Instant verifiedAt) {}

  /** A failing key whose owner has not been told yet. */
  record FailingKey(String userId, AiProvider provider, AiKeyFailureReason reason) {}

  /** The stored key row, or empty when the account has none for the provider. */
  Optional<Key> find(String userId, AiProvider provider);

  /** The account's keys without their secrets, for the settings page. */
  List<KeyInfo> list(String userId);

  /** Adds or replaces the key as {@code ACTIVE} and clears any failing mark. */
  void save(String userId, AiProvider provider, String apiKey, Instant now);

  /** Removes the key. True when there was one. */
  boolean delete(String userId, AiProvider provider);

  /** Marks an {@code ACTIVE} key as failing. True when this call made the change, false when the
   *  key is missing or already failing. */
  boolean markFailing(String userId, AiProvider provider, AiKeyFailureReason reason,
      Instant now);

  /** Failing keys whose owner has not had the "your key stopped working" email. */
  List<FailingKey> unnotifiedFailing();

  /** Claims the one email about this failing key. True when this call claimed it; false when it
   *  was already taken or the key is no longer failing. Saving a new key re-arms the claim for a
   *  later failure. */
  boolean claimFailingNotice(String userId, AiProvider provider, Instant at);

  /** The account that owns the bot, or empty for an unknown bot. */
  Optional<String> ownerOfBot(String botId);
}
