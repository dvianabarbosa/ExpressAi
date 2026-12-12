package com.expressai.persistence.voiceorder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "voice_orders")
public class VoiceOrderJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "client_order_id", nullable = false, unique = true)
  private String clientOrderId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  /** Digest of what was ordered — see VoiceOrder#orderFingerprint. Nullable: rows written before
   *  the replay guard existed carry none. */
  @Column(name = "order_fingerprint")
  private String orderFingerprint;

  @Column(name = "payment_id")
  private String paymentId;

  @Column(name = "item_count")
  private Integer itemCount;

  @Column(name = "total_minor")
  private Long totalMinor;

  @Column(name = "currency", length = 3)
  private String currency;

  @Column(name = "sent_to_whatsapp")
  private Boolean sentToWhatsapp;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "completed_at")
  private Instant completedAt;

  protected VoiceOrderJpaEntity() {}

  public VoiceOrderJpaEntity(
      String id,
      String clientOrderId,
      String conversationId,
      String orderFingerprint,
      String paymentId,
      Integer itemCount,
      Long totalMinor,
      String currency,
      Boolean sentToWhatsapp,
      Instant createdAt,
      Instant completedAt) {
    this.id = id;
    this.clientOrderId = clientOrderId;
    this.conversationId = conversationId;
    this.orderFingerprint = orderFingerprint;
    this.paymentId = paymentId;
    this.itemCount = itemCount;
    this.totalMinor = totalMinor;
    this.currency = currency;
    this.sentToWhatsapp = sentToWhatsapp;
    this.createdAt = createdAt;
    this.completedAt = completedAt;
  }

  public String getId() { return id; }
  public String getClientOrderId() { return clientOrderId; }
  public String getConversationId() { return conversationId; }
  public String getOrderFingerprint() { return orderFingerprint; }
  public String getPaymentId() { return paymentId; }
  public Integer getItemCount() { return itemCount; }
  public Long getTotalMinor() { return totalMinor; }
  public String getCurrency() { return currency; }
  public Boolean getSentToWhatsapp() { return sentToWhatsapp; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getCompletedAt() { return completedAt; }
}
