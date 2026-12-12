package com.expressai.application.port.out;

import com.expressai.domain.entity.ApiKey;
import com.expressai.domain.id.ApiKeyId;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository {

  Optional<ApiKey> findById(ApiKeyId id);

  List<ApiKey> findByBotId(BotId botId);

  /** Non-revoked key matching the SHA-256 hash of a presented raw key. */
  Optional<ApiKey> findActiveByKeyHash(String keyHash);

  ApiKey save(ApiKey key);
}
