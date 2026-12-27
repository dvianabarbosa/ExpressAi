package com.expressai.persistence.assistant;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface JpaAssistantProposalRepository
    extends JpaRepository<AssistantProposalJpaEntity, String> {

  List<AssistantProposalJpaEntity> findByOwnerConversationIdOrderByCreatedAtDesc(
      String ownerConversationId, Pageable page);

  List<AssistantProposalJpaEntity> findByOwnerConversationIdAndStatusOrderByCreatedAtAsc(
      String ownerConversationId, String status);

  List<AssistantProposalJpaEntity> findByStatusAndExpiresAtLessThanEqual(String status, Instant at);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("UPDATE AssistantProposalJpaEntity p SET p.status = :to, p.decidedAt = :at"
      + " WHERE p.id = :id AND p.status = :from")
  int transition(@Param("id") String id, @Param("from") String from, @Param("to") String to,
      @Param("at") Instant at);
}
