package com.expressai.persistence.apikey;

import com.expressai.application.port.out.ApiKeyRepository;
import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ApiKeyRepositoryAdapter implements ApiKeyRepository {

  private final JpaApiKeyRepository jpa;

  public ApiKeyRepositoryAdapter(JpaApiKeyRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Optional<ApiKey> findById(ApiKeyId id) {
    return jpa.findById(id.value()).map(ApiKeyRepositoryAdapter::toDomain);
  }

  @Override
  public List<ApiKey> findByBotId(BotId botId) {
    return jpa.findByBotIdOrderByCreatedAtAsc(botId.value()).stream()
        .map(ApiKeyRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<ApiKey> findActiveByKeyHash(String keyHash) {
    return jpa.findByKeyHashAndRevokedAtIsNull(keyHash).map(ApiKeyRepositoryAdapter::toDomain);
  }

  @Override
  public ApiKey save(ApiKey key) {
    ApiKeyJpaEntity row = jpa.findById(key.id().value())
        .orElseGet(() -> new ApiKeyJpaEntity(
            key.id().value(), key.botId().value(), key.name(), key.keyPrefix(), key.last4(),
            key.keyHash(), key.createdAt()));
    row.setLastUsedAt(key.lastUsedAt().orElse(null));
    row.setRevokedAt(key.revokedAt().orElse(null));
    jpa.save(row);
    return key;
  }

  private static ApiKey toDomain(ApiKeyJpaEntity row) {
    return ApiKey.rehydrate(
        ApiKeyId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getName(),
        row.getKeyPrefix(),
        row.getLast4(),
        row.getKeyHash(),
        row.getCreatedAt(),
        row.getLastUsedAt(),
        row.getRevokedAt());
  }
}
