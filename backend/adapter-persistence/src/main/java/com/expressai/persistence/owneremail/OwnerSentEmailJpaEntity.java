package com.expressai.persistence.owneremail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "owner_sent_emails")
public class OwnerSentEmailJpaEntity {

  @Id
  @Column(name = "message_id", nullable = false, updatable = false)
  private String messageId;

  @Column(name = "bot_id", nullable = false, updatable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false, updatable = false)
  private String conversationId;

  @Column(name = "to_address", nullable = false, updatable = false)
  private String toAddress;

  @Column(name = "subject", nullable = false, updatable = false)
  private String subject;

  @Column(name = "sent_at", nullable = false, updatable = false)
  private Instant sentAt;

  @Column(name = "replied_at")
  private Instant repliedAt;

  @Column(name = "reply_from")
  private String replyFrom;

  @Column(name = "reply_subject")
  private String replySubject;

  @Column(name = "notified_at")
  private Instant notifiedAt;

  protected OwnerSentEmailJpaEntity() {}

  public OwnerSentEmailJpaEntity(
      String messageId,
      String botId,
      String conversationId,
      String toAddress,
      String subject,
      Instant sentAt,
      Instant repliedAt,
      String replyFrom,
      String replySubject,
      Instant notifiedAt) {
    this.messageId = messageId;
    this.botId = botId;
    this.conversationId = conversationId;
    this.toAddress = toAddress;
    this.subject = subject;
    this.sentAt = sentAt;
    this.repliedAt = repliedAt;
    this.replyFrom = replyFrom;
    this.replySubject = replySubject;
    this.notifiedAt = notifiedAt;
  }

  public String getMessageId() { return messageId; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public String getToAddress() { return toAddress; }
  public String getSubject() { return subject; }
  public Instant getSentAt() { return sentAt; }
  public Instant getRepliedAt() { return repliedAt; }
  public String getReplyFrom() { return replyFrom; }
  public String getReplySubject() { return replySubject; }
  public Instant getNotifiedAt() { return notifiedAt; }
}
