package com.expressai.persistence.ownerevent;

import com.expressai.application.port.out.OwnerConversationEventRepository;
import com.expressai.domain.entity.OwnerConversationEvent;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
public class OwnerConversationEventRepositoryAdapter implements OwnerConversationEventRepository {

  private final JpaOwnerConversationEventRepository jpa;

  public OwnerConversationEventRepositoryAdapter(JpaOwnerConversationEventRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void save(OwnerConversationEvent event) {
    jpa.save(toRow(event));
  }

  @Override
  public List<BotId> botIdsWithPending() {
    return jpa.distinctBotIdsWithPending().stream().map(BotId::of).toList();
  }

  @Override
  public List<OwnerConversationEvent> findPendingByBot(BotId botId) {
    return jpa.findByBotIdAndNotifiedAtIsNullOrderByOccurredAtAsc(botId.value()).stream()
        .map(OwnerConversationEventRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<OwnerConversationEvent> findRecentByBot(BotId botId, Instant since, int limit) {
    return jpa.findByBotIdAndOccurredAtGreaterThanEqualOrderByOccurredAtDesc(
            botId.value(), since, PageRequest.of(0, Math.max(1, limit)))
        .stream()
        .map(OwnerConversationEventRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public boolean tryClaim(String id, Instant at) {
    return jpa.tryClaim(id, at) == 1;
  }

  @Override
  public void setOutcome(List<String> ids, OwnerConversationEvent.Outcome outcome) {
    if (ids.isEmpty()) {
      return;
    }
    jpa.setOutcome(ids, outcome.name());
  }

  static OwnerConversationEventJpaEntity toRow(OwnerConversationEvent e) {
    return new OwnerConversationEventJpaEntity(
        e.id(), e.botId().value(), e.conversationId().value(), e.kind().name(),
        e.contactLabel(), e.snippet(), e.orderCount(), e.previousVisitAt(), e.occurredAt(),
        e.notifiedAt(), e.outcome() == null ? null : e.outcome().name());
  }

  static OwnerConversationEvent toDomain(OwnerConversationEventJpaEntity row) {
    return new OwnerConversationEvent(
        row.getId(), BotId.of(row.getBotId()), ConversationId.of(row.getConversationId()),
        OwnerConversationEvent.Kind.valueOf(row.getKind()), row.getContactLabel(),
        row.getSnippet(), row.getOrderCount(), row.getPreviousVisitAt(), row.getOccurredAt(),
        row.getNotifiedAt(),
        row.getOutcome() == null ? null : OwnerConversationEvent.Outcome.valueOf(row.getOutcome()));
  }
}
