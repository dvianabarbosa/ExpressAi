package com.expressai.application.port.in;

import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.util.List;

/** The assistant's notes, as the owner edits them in Settings. */
public interface KnowledgeEntryUseCase {

  List<BotKnowledgeEntry> list(UserId userId, BotId botId);

  BotKnowledgeEntry create(UserId userId, BotId botId, String title, String body);

  BotKnowledgeEntry update(UserId userId, BotId botId, String entryId, String title, String body);

  void delete(UserId userId, BotId botId, String entryId);
}
