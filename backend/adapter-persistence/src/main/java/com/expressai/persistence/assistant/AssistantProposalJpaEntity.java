package com.expressai.persistence.assistant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "assistant_proposals")
public class AssistantProposalJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  String id;

  @Column(name = "bot_id", nullable = false)
  String botId;

  @Column(name = "owner_conversation_id", nullable = false)
  String ownerConversationId;

  @Column(name = "kind", nullable = false, length = 32)
  String kind;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
  Map<String, Object> payload;

  @Column(name = "summary", nullable = false)
  String summary;

  @Column(name = "status", nullable = false, length = 16)
  String status;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "expires_at", nullable = false)
  Instant expiresAt;

  @Column(name = "decided_at")
  Instant decidedAt;
}
