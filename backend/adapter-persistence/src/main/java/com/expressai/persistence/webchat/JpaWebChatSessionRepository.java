package com.expressai.persistence.webchat;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaWebChatSessionRepository extends JpaRepository<WebChatSessionJpaEntity, String> {

  Optional<WebChatSessionJpaEntity> findByIdAndBotId(String id, String botId);

  boolean existsByBotIdAndCodeAndCreatedAtGreaterThanEqual(
      String botId, String code, Instant since);
}
