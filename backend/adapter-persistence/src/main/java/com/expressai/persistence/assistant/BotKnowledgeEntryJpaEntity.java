package com.expressai.persistence.assistant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "bot_knowledge_entries")
public class BotKnowledgeEntryJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  String id;

  @Column(name = "bot_id", nullable = false)
  String botId;

  @Column(name = "title", nullable = false, length = 120)
  String title;

  @Column(name = "body", nullable = false, length = 2000)
  String body;

  @Column(name = "source", nullable = false, length = 16)
  String source;

  @Column(name = "created_at", nullable = false)
  Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  Instant updatedAt;
}
