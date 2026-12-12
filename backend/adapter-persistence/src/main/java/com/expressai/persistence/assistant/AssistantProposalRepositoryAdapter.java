package com.expressai.persistence.assistant;

import com.expressai.application.port.out.AssistantProposalRepository;
import com.expressai.domain.entity.AssistantProposal;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AssistantProposalRepositoryAdapter implements AssistantProposalRepository {

  private final JpaAssistantProposalRepository jpa;

  AssistantProposalRepositoryAdapter(JpaAssistantProposalRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public void insert(AssistantProposal p) {
    AssistantProposalJpaEntity row = new AssistantProposalJpaEntity();
    row.id = p.id();
    row.botId = p.botId().value();
    row.ownerConversationId = p.ownerConversationId().value();
    row.kind = p.kind().name();
    row.payload = p.payload();
    row.summary = p.summary();
    row.status = p.status().name();
    row.createdAt = p.createdAt();
    row.expiresAt = p.expiresAt();
    row.decidedAt = p.decidedAt();
    jpa.save(row);
  }

  @Override
  public Optional<AssistantProposal> findById(String id) {
    return jpa.findById(id).map(AssistantProposalRepositoryAdapter::toDomain);
  }

  @Override
  public List<AssistantProposal> findRecentByThread(ConversationId ownerThread, int limit) {
    return jpa.findByOwnerConversationIdOrderByCreatedAtDesc(
            ownerThread.value(), PageRequest.of(0, limit))
        .stream().map(AssistantProposalRepositoryAdapter::toDomain).toList();
  }

  @Override
  public List<AssistantProposal> findPendingByThread(ConversationId ownerThread) {
    return jpa.findByOwnerConversationIdAndStatusOrderByCreatedAtAsc(
            ownerThread.value(), AssistantProposal.Status.PENDING.name())
        .stream().map(AssistantProposalRepositoryAdapter::toDomain).toList();
  }

  @Override
  public List<AssistantProposal> findPendingExpiredBy(Instant now) {
    return jpa.findByStatusAndExpiresAtLessThanEqual(AssistantProposal.Status.PENDING.name(), now)
        .stream().map(AssistantProposalRepositoryAdapter::toDomain).toList();
  }

  @Override
  public boolean decide(String id, AssistantProposal.Status to, Instant at) {
    return jpa.transition(id, AssistantProposal.Status.PENDING.name(), to.name(), at) == 1;
  }

  @Override
  public void finish(String id, AssistantProposal.Status to, Instant at) {
    jpa.transition(id, AssistantProposal.Status.EXECUTING.name(), to.name(), at);
  }

  @Override
  @Transactional
  public void updateContent(String id, Map<String, Object> payload, String summary) {
    jpa.findById(id).ifPresent(row -> {
      row.payload = payload;
      row.summary = summary;
      jpa.save(row);
    });
  }

  private static AssistantProposal toDomain(AssistantProposalJpaEntity row) {
    return new AssistantProposal(row.id, BotId.of(row.botId),
        ConversationId.of(row.ownerConversationId), AssistantProposal.Kind.valueOf(row.kind),
        row.payload, row.summary, AssistantProposal.Status.valueOf(row.status), row.createdAt,
        row.expiresAt, row.decidedAt);
  }
}
