package com.expressai.persistence.apikey;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaApiKeyRepository extends JpaRepository<ApiKeyJpaEntity, String> {

  List<ApiKeyJpaEntity> findByBotIdOrderByCreatedAtAsc(String botId);

  Optional<ApiKeyJpaEntity> findByKeyHashAndRevokedAtIsNull(String keyHash);
}
