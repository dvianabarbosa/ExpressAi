package com.expressai.persistence.owneraction;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaPendingOwnerActionRepository
    extends JpaRepository<PendingOwnerActionJpaEntity, String> {

  Optional<PendingOwnerActionJpaEntity> findByConversationIdAndExpiresAtAfter(
      String conversationId, Instant now);
}
