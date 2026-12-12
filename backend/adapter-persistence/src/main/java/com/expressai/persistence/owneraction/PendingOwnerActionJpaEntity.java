package com.expressai.persistence.owneraction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "pending_owner_actions")
public class PendingOwnerActionJpaEntity {

  @Id
  @Column(name = "conversation_id", nullable = false, updatable = false)
  private String conversationId;

  @Column(name = "tool", nullable = false, length = 64)
  private String tool;

  @Column(name = "args_json", nullable = false)
  private String argsJson;

  @Column(name = "summary", nullable = false)
  private String summary;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected PendingOwnerActionJpaEntity() {}

  public PendingOwnerActionJpaEntity(
      String conversationId, String tool, String argsJson, String summary,
      Instant expiresAt, Instant createdAt) {
    this.conversationId = conversationId;
    this.tool = tool;
    this.argsJson = argsJson;
    this.summary = summary;
    this.expiresAt = expiresAt;
    this.createdAt = createdAt;
  }

  public String getConversationId() { return conversationId; }
  public String getTool() { return tool; }
  public String getArgsJson() { return argsJson; }
  public String getSummary() { return summary; }
  public Instant getExpiresAt() { return expiresAt; }
  public Instant getCreatedAt() { return createdAt; }

  public void setTool(String v) { this.tool = v; }
  public void setArgsJson(String v) { this.argsJson = v; }
  public void setSummary(String v) { this.summary = v; }
  public void setExpiresAt(Instant v) { this.expiresAt = v; }
  public void setCreatedAt(Instant v) { this.createdAt = v; }
}
