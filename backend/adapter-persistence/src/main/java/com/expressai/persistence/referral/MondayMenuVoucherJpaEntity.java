package com.expressai.persistence.referral;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "monday_menu_vouchers")
public class MondayMenuVoucherJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "referrer_conversation_id", nullable = false)
  private String referrerConversationId;

  @Column(name = "code", nullable = false, length = 48)
  private String code;

  @Column(name = "milestone", nullable = false)
  private int milestone;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "redeemed_at")
  private Instant redeemedAt;

  protected MondayMenuVoucherJpaEntity() {}

  public MondayMenuVoucherJpaEntity(
      String id,
      String botId,
      String referrerConversationId,
      String code,
      int milestone,
      Instant createdAt,
      Instant redeemedAt) {
    this.id = id;
    this.botId = botId;
    this.referrerConversationId = referrerConversationId;
    this.code = code;
    this.milestone = milestone;
    this.createdAt = createdAt;
    this.redeemedAt = redeemedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getReferrerConversationId() { return referrerConversationId; }
  public String getCode() { return code; }
  public int getMilestone() { return milestone; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getRedeemedAt() { return redeemedAt; }

  public void setRedeemedAt(Instant redeemedAt) { this.redeemedAt = redeemedAt; }
}
