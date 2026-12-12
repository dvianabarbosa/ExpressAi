package com.expressai.persistence.owneraction;

import com.expressai.application.port.out.OwnerActionLogRepository;
import com.expressai.domain.entity.OwnerActionRecord;
import com.expressai.domain.id.ConversationId;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
public class OwnerActionLogRepositoryAdapter implements OwnerActionLogRepository {

  private final JpaOwnerActionLogRepository jpa;

  public OwnerActionLogRepositoryAdapter(JpaOwnerActionLogRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void append(OwnerActionRecord record) {
    jpa.save(new OwnerActionLogJpaEntity(
        record.id(),
        record.conversationId().value(),
        record.tool(),
        record.summary(),
        record.status().name(),
        record.detail(),
        record.settledAt(),
        record.actor().name(),
        record.targetConversationId() == null ? null : record.targetConversationId().value()));
  }

  @Override
  public List<OwnerActionRecord> recentByConversation(ConversationId id, int limit) {
    return jpa.findByConversationIdOrderBySettledAtDesc(id.value(), PageRequest.of(0, limit))
        .stream()
        .map(OwnerActionLogRepositoryAdapter::toDomain)
        .toList();
  }

  static OwnerActionRecord toDomain(OwnerActionLogJpaEntity row) {
    return new OwnerActionRecord(
        row.getId(),
        ConversationId.of(row.getConversationId()),
        row.getTool(),
        row.getSummary(),
        OwnerActionRecord.Status.valueOf(row.getStatus()),
        row.getDetail(),
        row.getSettledAt(),
        OwnerActionRecord.Actor.valueOf(row.getActor()),
        row.getTargetConversationId() == null
            ? null : ConversationId.of(row.getTargetConversationId()));
  }
}
