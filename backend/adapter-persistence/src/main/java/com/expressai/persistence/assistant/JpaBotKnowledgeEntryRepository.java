package com.expressai.persistence.assistant;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaBotKnowledgeEntryRepository
    extends JpaRepository<BotKnowledgeEntryJpaEntity, String> {

  List<BotKnowledgeEntryJpaEntity> findByBotIdOrderByCreatedAtAsc(String botId);
}
