package com.expressai.persistence.aikeys;

import com.expressai.application.port.out.AccountAiKeyRepository;
import com.expressai.application.port.out.SecretCipher;
import com.expressai.domain.enums.AiKeyFailureReason;
import com.expressai.domain.enums.AiKeyStatus;
import com.expressai.domain.enums.AiProvider;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AccountAiKeyRepositoryAdapter implements AccountAiKeyRepository {

  private final JpaAccountAiKeyRepository jpa;
  private final SecretCipher cipher;

  public AccountAiKeyRepositoryAdapter(JpaAccountAiKeyRepository jpa, SecretCipher cipher) {
    this.jpa = jpa;
    this.cipher = cipher;
  }

  @Override
  public Optional<Key> find(String userId, AiProvider provider) {
    return jpa.findById(id(userId, provider)).map(AccountAiKeyRepositoryAdapter::toKey);
  }

  @Override
  public List<KeyInfo> list(String userId) {
    return jpa.findByUser(userId).stream()
        .map(row -> new KeyInfo(AiProvider.valueOf(row.getId().getProvider()),
            AiKeyStatus.valueOf(row.getStatus()), row.getKeyLast4(), reason(row),
            row.getVerifiedAt()))
        .toList();
  }

  @Override
  @Transactional
  public void save(String userId, AiProvider provider, String apiKey, Instant now) {
    AccountAiKeyJpaEntity row = jpa.findById(id(userId, provider))
        .orElseGet(() -> new AccountAiKeyJpaEntity(id(userId, provider)));
    row.setKeyCipher(cipher.encrypt(apiKey));
    row.setKeyLast4(last4(apiKey));
    row.setStatus(AiKeyStatus.ACTIVE.name());
    row.setVerifiedAt(now);
    row.setFailingSince(null);
    row.setFailingReason(null);
    row.setFailingNotifiedAt(null);
    row.setUpdatedAt(now);
    jpa.save(row);
  }

  @Override
  @Transactional
  public boolean delete(String userId, AiProvider provider) {
    AccountAiKeyId id = id(userId, provider);
    if (!jpa.existsById(id)) {
      return false;
    }
    jpa.deleteById(id);
    return true;
  }

  @Override
  @Transactional
  public boolean markFailing(String userId, AiProvider provider, AiKeyFailureReason reason,
      Instant now) {
    Optional<AccountAiKeyJpaEntity> found = jpa.findById(id(userId, provider));
    if (found.isEmpty() || !AiKeyStatus.ACTIVE.name().equals(found.get().getStatus())) {
      return false;
    }
    AccountAiKeyJpaEntity row = found.get();
    row.setStatus(AiKeyStatus.FAILING.name());
    row.setFailingSince(now);
    row.setFailingReason(reason.name());
    row.setFailingNotifiedAt(null);
    row.setUpdatedAt(now);
    jpa.save(row);
    return true;
  }

  @Override
  public List<FailingKey> unnotifiedFailing() {
    return jpa.findFailingUnnotified().stream()
        .map(row -> new FailingKey(row.getId().getUserId(),
            AiProvider.valueOf(row.getId().getProvider()), reason(row)))
        .toList();
  }

  @Override
  @Transactional
  public boolean claimFailingNotice(String userId, AiProvider provider, Instant at) {
    return jpa.claimFailingNotice(userId, provider.name(), at) == 1;
  }

  @Override
  public Optional<String> ownerOfBot(String botId) {
    return jpa.findOwnerOfBot(botId);
  }

  private static AccountAiKeyId id(String userId, AiProvider provider) {
    return new AccountAiKeyId(userId, provider.name());
  }

  private static String last4(String apiKey) {
    String trimmed = apiKey.strip();
    return trimmed.substring(Math.max(0, trimmed.length() - 4));
  }

  private static AiKeyFailureReason reason(AccountAiKeyJpaEntity row) {
    return row.getFailingReason() == null
        ? null : AiKeyFailureReason.valueOf(row.getFailingReason());
  }

  private static Key toKey(AccountAiKeyJpaEntity row) {
    return new Key(row.getId().getUserId(), AiProvider.valueOf(row.getId().getProvider()),
        row.getKeyCipher(), row.getKeyLast4(), AiKeyStatus.valueOf(row.getStatus()),
        row.getVerifiedAt(), row.getFailingSince(), reason(row));
  }
}
