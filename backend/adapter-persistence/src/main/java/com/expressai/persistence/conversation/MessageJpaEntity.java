package com.expressai.persistence.conversation;

import com.expressai.domain.enums.MessageDeliveryStatus;
import com.expressai.domain.enums.MessageMediaType;
import com.expressai.domain.enums.ActionCard;
import com.expressai.domain.enums.MessageOrigin;
import com.expressai.domain.enums.MessageRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "messages")
public class MessageJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", nullable = false)
  private MessageRole role;

  @Column(name = "content", nullable = false)
  private String content;

  @Column(name = "manual_reply", nullable = false)
  private boolean manualReply;

  @Enumerated(EnumType.STRING)
  @Column(name = "delivery_status", nullable = false)
  private MessageDeliveryStatus deliveryStatus;

  @Column(name = "waba_message_id")
  private String wabaMessageId;

  @Column(name = "failure_reason", columnDefinition = "text")
  private String failureReason;

  @Enumerated(EnumType.STRING)
  @Column(name = "media_type")
  private MessageMediaType mediaType;

  @Column(name = "media_mime_type")
  private String mediaMimeType;

  @Column(name = "media_filename")
  private String mediaFilename;

  @Column(name = "media_storage_key")
  private String mediaStorageKey;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "origin", length = 16)
  private MessageOrigin origin;

  @Enumerated(EnumType.STRING)
  @Column(name = "action_card", length = 32)
  private ActionCard actionCard;

  protected MessageJpaEntity() {}

  public MessageJpaEntity(
      String id,
      String conversationId,
      MessageRole role,
      String content,
      boolean manualReply,
      MessageDeliveryStatus deliveryStatus,
      String wabaMessageId,
      Instant createdAt) {
    this.id = id;
    this.conversationId = conversationId;
    this.role = role;
    this.content = content;
    this.manualReply = manualReply;
    this.deliveryStatus = deliveryStatus;
    this.wabaMessageId = wabaMessageId;
    this.createdAt = createdAt;
  }

  public MessageJpaEntity(
      String id,
      String conversationId,
      MessageRole role,
      String content,
      boolean manualReply,
      MessageDeliveryStatus deliveryStatus,
      String wabaMessageId,
      Instant createdAt,
      MessageMediaType mediaType,
      String mediaMimeType,
      String mediaFilename,
      String mediaStorageKey) {
    this(id, conversationId, role, content, manualReply, deliveryStatus, wabaMessageId, createdAt);
    this.mediaType = mediaType;
    this.mediaMimeType = mediaMimeType;
    this.mediaFilename = mediaFilename;
    this.mediaStorageKey = mediaStorageKey;
  }

  public String getId() { return id; }
  public String getConversationId() { return conversationId; }
  public MessageRole getRole() { return role; }
  public String getContent() { return content; }
  public boolean isManualReply() { return manualReply; }
  public MessageDeliveryStatus getDeliveryStatus() { return deliveryStatus; }
  public String getWabaMessageId() { return wabaMessageId; }
  public String getFailureReason() { return failureReason; }
  public MessageMediaType getMediaType() { return mediaType; }
  public String getMediaMimeType() { return mediaMimeType; }
  public String getMediaFilename() { return mediaFilename; }
  public String getMediaStorageKey() { return mediaStorageKey; }
  public Instant getCreatedAt() { return createdAt; }
  public MessageOrigin getOrigin() { return origin; }
  public void setOrigin(MessageOrigin origin) { this.origin = origin; }
  public ActionCard getActionCard() { return actionCard; }
  public void setActionCard(ActionCard actionCard) { this.actionCard = actionCard; }

  public void setDeliveryStatus(MessageDeliveryStatus deliveryStatus) {
    this.deliveryStatus = deliveryStatus;
  }

  public void setWabaMessageId(String wabaMessageId) {
    this.wabaMessageId = wabaMessageId;
  }

  public void setFailureReason(String failureReason) {
    this.failureReason = failureReason;
  }
}
