package com.expressai.application.service;

import com.expressai.application.port.in.KnowledgeEntryUseCase;
import com.expressai.application.port.out.BotKnowledgeEntryRepository;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.BotKnowledgeEntry;
import com.expressai.domain.exception.AssistantNotFoundException;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class KnowledgeEntryService implements KnowledgeEntryUseCase {

  private final BotRepository bots;
  private final BotKnowledgeEntryRepository entries;
  private final IdGenerator ids;
  private final Clock clock;

  public KnowledgeEntryService(BotRepository bots, BotKnowledgeEntryRepository entries,
      IdGenerator ids, Clock clock) {
    this.bots = Objects.requireNonNull(bots);
    this.entries = Objects.requireNonNull(entries);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
  }

  @Override
  public List<BotKnowledgeEntry> list(UserId userId, BotId botId) {
    owned(userId, botId);
    return entries.findByBot(botId);
  }

  @Override
  public BotKnowledgeEntry create(UserId userId, BotId botId, String title, String body) {
    owned(userId, botId);
    Instant now = clock.now();
    BotKnowledgeEntry entry = new BotKnowledgeEntry(
        ids.newId(), botId, title, body, BotKnowledgeEntry.Source.OWNER, now, now);
    entries.save(entry);
    return entry;
  }

  @Override
  public BotKnowledgeEntry update(
      UserId userId, BotId botId, String entryId, String title, String body) {
    owned(userId, botId);
    BotKnowledgeEntry edited = entry(botId, entryId).edited(title, body, clock.now());
    entries.save(edited);
    return edited;
  }

  @Override
  public void delete(UserId userId, BotId botId, String entryId) {
    owned(userId, botId);
    entries.delete(entry(botId, entryId).id());
  }

  private void owned(UserId userId, BotId botId) {
    bots.findById(botId)
        .filter(b -> b.ownerId().equals(userId))
        .orElseThrow(() -> new BotNotFoundException(botId));
  }

  private BotKnowledgeEntry entry(BotId botId, String entryId) {
    return entries.findById(entryId)
        .filter(e -> e.botId().equals(botId))
        .orElseThrow(() -> new AssistantNotFoundException("knowledge entry not found"));
  }
}
