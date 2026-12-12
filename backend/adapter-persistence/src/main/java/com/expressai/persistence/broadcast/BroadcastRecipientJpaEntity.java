package com.expressai.persistence.broadcast;

import com.expressai.domain.enums.MessageDeliveryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "broadcast_recipients")
public class BroadcastRecipientJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "broadcast_id", nullable = false)
  private String broadcastId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "whatsapp_jid", nullable = false, length = 191)
  private String whatsappJid;

  @Column(name = "message_id")
  private String messageId;

  @Column(name = "waba_message_id")
  private String wabaMessageId;

  @Enumerated(EnumType.STRING)
  @Column(name = "delivery_status", nullable = false)
  private MessageDeliveryStatus deliveryStatus;

  @Column(name = "failure_reason", columnDefinition = "text")
  private String failureReason;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected BroadcastRecipientJpaEntity() {}

  public BroadcastRecipientJpaEntity(
      String id,
      String broadcastId,
      String conversationId,
      String whatsappJid,
      String messageId,
      String wabaMessageId,
      MessageDeliveryStatus deliveryStatus,
      String failureReason,
      Instant createdAt) {
    this.id = id;
    this.broadcastId = broadcastId;
    this.conversationId = conversationId;
    this.whatsappJid = whatsappJid;
    this.messageId = messageId;
    this.wabaMessageId = wabaMessageId;
    this.deliveryStatus = deliveryStatus;
    this.failureReason = failureReason;
    this.createdAt = createdAt;
  }

  public String getId() { return id; }
  public String getBroadcastId() { return broadcastId; }
  public String getConversationId() { return conversationId; }
  public String getWhatsappJid() { return whatsappJid; }
  public String getMessageId() { return messageId; }
  public String getWabaMessageId() { return wabaMessageId; }
  public MessageDeliveryStatus getDeliveryStatus() { return deliveryStatus; }
  public String getFailureReason() { return failureReason; }
  public Instant getCreatedAt() { return createdAt; }

  public void setWabaMessageId(String wabaMessageId) { this.wabaMessageId = wabaMessageId; }
  public void setDeliveryStatus(MessageDeliveryStatus deliveryStatus) { this.deliveryStatus = deliveryStatus; }
  public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
