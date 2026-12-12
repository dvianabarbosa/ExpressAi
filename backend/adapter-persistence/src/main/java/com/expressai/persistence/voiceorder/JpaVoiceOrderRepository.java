package com.expressai.persistence.voiceorder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaVoiceOrderRepository extends JpaRepository<VoiceOrderJpaEntity, String> {

  Optional<VoiceOrderJpaEntity> findByClientOrderId(String clientOrderId);

  void deleteByClientOrderId(String clientOrderId);

  /** Backs {@code VoiceOrderRepository#findRecentDuplicate}. Returns a list capped at one rather
   *  than an {@code Optional} because the underlying index can legitimately match several rows
   *  (an order genuinely repeated later in the day); the newest is the one a replay would be
   *  replaying. */
  List<VoiceOrderJpaEntity>
      findByConversationIdAndOrderFingerprintAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
          String conversationId, String orderFingerprint, Instant createdAt, Limit limit);
}
