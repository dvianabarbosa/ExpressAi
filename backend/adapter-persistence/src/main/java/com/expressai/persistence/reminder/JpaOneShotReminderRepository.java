package com.expressai.persistence.reminder;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaOneShotReminderRepository extends JpaRepository<OneShotReminderJpaEntity, String> {

  List<OneShotReminderJpaEntity> findByFiredAtIsNullAndFireAtLessThanEqualOrderByFireAtAsc(
      Instant cutoff);

  @org.springframework.transaction.annotation.Transactional
  long deleteByConversationIdAndFiredAtIsNull(String conversationId);
}
