package com.expressai.persistence.webchat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "web_chat_messages")
public class WebChatMessageJpaEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "seq", nullable = false, updatable = false)
  private Long seq;

  @Column(name = "session_id", nullable = false, updatable = false)
  private String sessionId;

  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "direction", nullable = false, length = 8, updatable = false)
  private String direction;

  @Column(name = "text", nullable = false, updatable = false)
  private String text;

  @Column(name = "forward_state", length = 8)
  private String forwardState;

  @Column(name = "forward_wamid")
  private String forwardWamid;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected WebChatMessageJpaEntity() {}

  public WebChatMessageJpaEntity(
      String sessionId, String botId, String direction, String text, String forwardState,
      String forwardWamid, Instant createdAt) {
    this.sessionId = sessionId;
    this.botId = botId;
    this.direction = direction;
    this.text = text;
    this.forwardState = forwardState;
    this.forwardWamid = forwardWamid;
    this.createdAt = createdAt;
  }

  public Long getSeq() { return seq; }
  public String getSessionId() { return sessionId; }
  public String getBotId() { return botId; }
  public String getDirection() { return direction; }
  public String getText() { return text; }
  public String getForwardState() { return forwardState; }
  public String getForwardWamid() { return forwardWamid; }
  public Instant getCreatedAt() { return createdAt; }
}
