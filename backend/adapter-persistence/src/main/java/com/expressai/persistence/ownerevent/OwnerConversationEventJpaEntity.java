package com.expressai.persistence.ownerevent;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "owner_conversation_events")
public class OwnerConversationEventJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false, updatable = false)
  private String conversationId;

  @Column(name = "kind", nullable = false, length = 16)
  private String kind;

  @Column(name = "contact_label", nullable = false, length = 191)
  private String contactLabel;

  @Column(name = "snippet", nullable = false, length = 160)
  private String snippet;

  @Column(name = "order_count", nullable = false)
  private int orderCount;

  @Column(name = "previous_visit_at")
  private Instant previousVisitAt;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "notified_at")
  private Instant notifiedAt;

  @Column(name = "outcome", length = 16)
  private String outcome;

  protected OwnerConversationEventJpaEntity() {}

  public OwnerConversationEventJpaEntity(
      String id, String botId, String conversationId, String kind, String contactLabel,
      String snippet, int orderCount, Instant previousVisitAt, Instant occurredAt,
      Instant notifiedAt, String outcome) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.kind = kind;
    this.contactLabel = contactLabel;
    this.snippet = snippet;
    this.orderCount = orderCount;
    this.previousVisitAt = previousVisitAt;
    this.occurredAt = occurredAt;
    this.notifiedAt = notifiedAt;
    this.outcome = outcome;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public String getKind() { return kind; }
  public String getContactLabel() { return contactLabel; }
  public String getSnippet() { return snippet; }
  public int getOrderCount() { return orderCount; }
  public Instant getPreviousVisitAt() { return previousVisitAt; }
  public Instant getOccurredAt() { return occurredAt; }
  public Instant getNotifiedAt() { return notifiedAt; }
  public String getOutcome() { return outcome; }
}
