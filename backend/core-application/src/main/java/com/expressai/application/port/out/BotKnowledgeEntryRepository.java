package com.expressai.application.port.out;

import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;

public interface BotKnowledgeEntryRepository {

  /** The assistant's entries, oldest first. */
  List<BotKnowledgeEntry> findByBot(BotId botId);

  Optional<BotKnowledgeEntry> findById(String id);

  void save(BotKnowledgeEntry entry);

  void delete(String id);
}
