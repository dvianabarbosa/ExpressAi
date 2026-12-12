package com.expressai.persistence.assistant;

import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class BotKnowledgeEntryRepositoryAdapter implements BotKnowledgeEntryRepository {

  private final JpaBotKnowledgeEntryRepository jpa;

  BotKnowledgeEntryRepositoryAdapter(JpaBotKnowledgeEntryRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public List<BotKnowledgeEntry> findByBot(BotId botId) {
    return jpa.findByBotIdOrderByCreatedAtAsc(botId.value()).stream()
        .map(BotKnowledgeEntryRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<BotKnowledgeEntry> findById(String id) {
    return jpa.findById(id).map(BotKnowledgeEntryRepositoryAdapter::toDomain);
  }

  @Override
  public void save(BotKnowledgeEntry entry) {
    BotKnowledgeEntryJpaEntity row = new BotKnowledgeEntryJpaEntity();
    row.id = entry.id();
    row.botId = entry.botId().value();
    row.title = entry.title();
    row.body = entry.body();
    row.source = entry.source().name();
    row.createdAt = entry.createdAt();
    row.updatedAt = entry.updatedAt();
    jpa.save(row);
  }

  @Override
  public void delete(String id) {
    jpa.deleteById(id);
  }

  private static BotKnowledgeEntry toDomain(BotKnowledgeEntryJpaEntity row) {
    return new BotKnowledgeEntry(row.id, BotId.of(row.botId), row.title, row.body,
        BotKnowledgeEntry.Source.valueOf(row.source), row.createdAt, row.updatedAt);
  }
}
