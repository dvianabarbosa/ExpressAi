package com.expressai.persistence.referral;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "referral_discounts")
public class ReferralDiscountJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "percent_off", nullable = false)
  private int percentOff;

  @Column(name = "reason", nullable = false, length = 32)
  private String reason;

  @Column(name = "code", nullable = false, length = 48)
  private String code;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "applied_at")
  private Instant appliedAt;

  @Column(name = "customer_notified_at")
  private Instant customerNotifiedAt;

  protected ReferralDiscountJpaEntity() {}

  public ReferralDiscountJpaEntity(
      String id,
      String botId,
      String conversationId,
      int percentOff,
      String reason,
      String code,
      String status,
      Instant createdAt,
      Instant appliedAt) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.percentOff = percentOff;
    this.reason = reason;
    this.code = code;
    this.status = status;
    this.createdAt = createdAt;
    this.appliedAt = appliedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public int getPercentOff() { return percentOff; }
  public String getReason() { return reason; }
  public String getCode() { return code; }
  public String getStatus() { return status; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getAppliedAt() { return appliedAt; }
  public Instant getCustomerNotifiedAt() { return customerNotifiedAt; }

  public void setStatus(String status) { this.status = status; }
  public void setAppliedAt(Instant appliedAt) { this.appliedAt = appliedAt; }

  public void setCustomerNotifiedAt(Instant customerNotifiedAt) {
    this.customerNotifiedAt = customerNotifiedAt;
  }
}
