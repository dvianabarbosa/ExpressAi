package com.expressai.persistence.referral;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "referrals")
public class ReferralJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "referrer_conversation_id", nullable = false)
  private String referrerConversationId;

  @Column(name = "referee_conversation_id", nullable = false)
  private String refereeConversationId;

  @Column(name = "code_used", nullable = false, length = 32)
  private String codeUsed;

  @Column(name = "status", nullable = false, length = 32)
  private String status;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Column(name = "reminder_qualified_at")
  private Instant reminderQualifiedAt;

  protected ReferralJpaEntity() {}

  public ReferralJpaEntity(
      String id,
      String botId,
      String referrerConversationId,
      String refereeConversationId,
      String codeUsed,
      String status,
      Instant createdAt,
      Instant completedAt) {
    this.id = id;
    this.botId = botId;
    this.referrerConversationId = referrerConversationId;
    this.refereeConversationId = refereeConversationId;
    this.codeUsed = codeUsed;
    this.status = status;
    this.createdAt = createdAt;
    this.completedAt = completedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getReferrerConversationId() { return referrerConversationId; }
  public String getRefereeConversationId() { return refereeConversationId; }
  public String getCodeUsed() { return codeUsed; }
  public String getStatus() { return status; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getCompletedAt() { return completedAt; }
  public Instant getReminderQualifiedAt() { return reminderQualifiedAt; }

  public void setStatus(String status) { this.status = status; }
  public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
  public void setReminderQualifiedAt(Instant reminderQualifiedAt) {
    this.reminderQualifiedAt = reminderQualifiedAt;
  }
}
