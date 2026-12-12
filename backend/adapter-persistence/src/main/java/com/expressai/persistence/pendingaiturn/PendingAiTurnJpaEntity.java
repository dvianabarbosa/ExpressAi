package com.expressai.persistence.pendingaiturn;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Row mapping for {@code pending_ai_turns}. Every write goes through a native query on
 *  {@link JpaPendingAiTurnRepository}; this type exists so Hibernate's {@code ddl-auto=validate}
 *  can check the schema and so the claim can project rows back. */
@Entity
@Table(name = "pending_ai_turns")
public class PendingAiTurnJpaEntity {

  @Id
  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "first_seen_at", nullable = false)
  private Instant firstSeenAt;

  @Column(name = "fire_at", nullable = false)
  private Instant fireAt;

  @Column(name = "revision", nullable = false)
  private long revision;

  @Column(name = "claimed_at")
  private Instant claimedAt;

  protected PendingAiTurnJpaEntity() {}

  public String getConversationId() { return conversationId; }
  public String getBotId() { return botId; }
  public Instant getFirstSeenAt() { return firstSeenAt; }
  public Instant getFireAt() { return fireAt; }
  public long getRevision() { return revision; }
  public Instant getClaimedAt() { return claimedAt; }
}
