package com.expressai.persistence.owneraction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "owner_action_log")
public class OwnerActionLogJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "conversation_id", nullable = false, updatable = false)
  private String conversationId;

  @Column(name = "tool", nullable = false, length = 64)
  private String tool;

  @Column(name = "summary", nullable = false)
  private String summary;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "detail")
  private String detail;

  @Column(name = "settled_at", nullable = false)
  private Instant settledAt;

  @Column(name = "actor", nullable = false, length = 16)
  private String actor = "OWNER";

  @Column(name = "target_conversation_id")
  private String targetConversationId;

  protected OwnerActionLogJpaEntity() {}

  public OwnerActionLogJpaEntity(String id, String conversationId, String tool, String summary,
      String status, String detail, Instant settledAt, String actor, String targetConversationId) {
    this.id = id;
    this.conversationId = conversationId;
    this.tool = tool;
    this.summary = summary;
    this.status = status;
    this.detail = detail;
    this.settledAt = settledAt;
    this.actor = actor;
    this.targetConversationId = targetConversationId;
  }

  public String getId() { return id; }
  public String getConversationId() { return conversationId; }
  public String getTool() { return tool; }
  public String getSummary() { return summary; }
  public String getStatus() { return status; }
  public String getDetail() { return detail; }
  public Instant getSettledAt() { return settledAt; }
  public String getActor() { return actor; }
  public String getTargetConversationId() { return targetConversationId; }
}
