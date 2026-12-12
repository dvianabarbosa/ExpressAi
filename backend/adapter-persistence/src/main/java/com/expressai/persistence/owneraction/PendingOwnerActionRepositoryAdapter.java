package com.expressai.persistence.owneraction;

import com.expressai.application.port.out.PendingOwnerActionRepository;
import com.expressai.domain.entity.PendingOwnerAction;
import com.expressai.domain.id.ConversationId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class PendingOwnerActionRepositoryAdapter implements PendingOwnerActionRepository {

  private static final ObjectMapper JSON = new ObjectMapper();

  private final JpaPendingOwnerActionRepository jpa;
  private final com.expressai.application.port.out.Clock clock;

  public PendingOwnerActionRepositoryAdapter(
      JpaPendingOwnerActionRepository jpa, com.expressai.application.port.out.Clock clock) {
    this.jpa = jpa;
    this.clock = clock;
  }

  @Override
  public void put(PendingOwnerAction action) {
    jpa.save(toRow(action, clock.now()));
  }

  @Override
  public Optional<PendingOwnerAction> findActiveByConversation(ConversationId id, Instant now) {
    return jpa.findByConversationIdAndExpiresAtAfter(id.value(), now)
        .map(PendingOwnerActionRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<PendingOwnerAction> findAnyByConversation(ConversationId id) {
    return jpa.findById(id.value()).map(PendingOwnerActionRepositoryAdapter::toDomain);
  }

  @Override
  public void delete(ConversationId id) {
    jpa.deleteById(id.value());
  }

  static PendingOwnerActionJpaEntity toRow(PendingOwnerAction action, Instant createdAt) {
    try {
      return new PendingOwnerActionJpaEntity(
          action.conversationId().value(),
          action.tool(),
          JSON.writeValueAsString(action.args()),
          action.summary(),
          action.expiresAt(),
          createdAt);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("could not serialize pending action args", e);
    }
  }

  static PendingOwnerAction toDomain(PendingOwnerActionJpaEntity row) {
    try {
      Map<String, String> args = JSON.readValue(
          row.getArgsJson(), new TypeReference<LinkedHashMap<String, String>>() {});
      return new PendingOwnerAction(
          ConversationId.of(row.getConversationId()), row.getTool(), args, row.getSummary(),
          row.getExpiresAt());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("could not deserialize pending action args", e);
    }
  }
}
