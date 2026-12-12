package com.expressai.persistence.webchat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "web_chat_sessions")
public class WebChatSessionJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "code", nullable = false, length = 8)
  private String code;

  @Column(name = "visitor_name", length = 60)
  private String visitorName;

  @Column(name = "context")
  private String context;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "last_visitor_at", nullable = false)
  private Instant lastVisitorAt;

  @Column(name = "alerted_at")
  private Instant alertedAt;

  @Column(name = "conversation_id")
  private String conversationId;

  protected WebChatSessionJpaEntity() {}

  public WebChatSessionJpaEntity(
      String id, String botId, String code, String visitorName, String context,
      Instant createdAt, Instant lastVisitorAt, Instant alertedAt, String conversationId) {
    this.id = id;
    this.botId = botId;
    this.code = code;
    this.visitorName = visitorName;
    this.context = context;
    this.createdAt = createdAt;
    this.lastVisitorAt = lastVisitorAt;
    this.alertedAt = alertedAt;
    this.conversationId = conversationId;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getCode() { return code; }
  public String getVisitorName() { return visitorName; }
  public String getContext() { return context; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getLastVisitorAt() { return lastVisitorAt; }
  public Instant getAlertedAt() { return alertedAt; }
  public String getConversationId() { return conversationId; }
}
