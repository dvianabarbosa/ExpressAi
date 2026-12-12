package com.expressai.persistence.broadcast;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBroadcastRepository extends JpaRepository<BroadcastJpaEntity, String> {

  List<BroadcastJpaEntity> findByBotIdOrderByCreatedAtDesc(String botId);
}
