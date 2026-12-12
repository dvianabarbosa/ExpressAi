package com.expressai.persistence.broadcast;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBroadcastRecipientRepository
    extends JpaRepository<BroadcastRecipientJpaEntity, String> {

  List<BroadcastRecipientJpaEntity> findByBroadcastIdOrderByCreatedAtAsc(String broadcastId);

  Optional<BroadcastRecipientJpaEntity> findByWabaMessageId(String wabaMessageId);

  void deleteByBroadcastId(String broadcastId);
}
