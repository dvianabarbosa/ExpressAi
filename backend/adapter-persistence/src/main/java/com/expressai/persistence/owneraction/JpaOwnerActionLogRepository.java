package com.expressai.persistence.owneraction;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaOwnerActionLogRepository extends JpaRepository<OwnerActionLogJpaEntity, String> {

  List<OwnerActionLogJpaEntity> findByConversationIdOrderBySettledAtDesc(
      String conversationId, Pageable pageable);
}
