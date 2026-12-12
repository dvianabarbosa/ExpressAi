package com.expressai.persistence.conversation;

import com.expressai.domain.valuetype.CustomerMemory;
import com.expressai.domain.valuetype.MealPlannerSettings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "conversations")
public class ConversationJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "whatsapp_jid", nullable = false, length = 191)
  private String whatsappJid;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Column(name = "bot_paused_at")
  private Instant botPausedAt;

  @Column(name = "display_phone", length = 10)
  private String displayPhone;

  @Column(name = "daily_reminder_opt_in", nullable = false)
  private boolean dailyReminderOptIn;

  @Column(name = "daily_reminder_opt_in_at")
  private Instant dailyReminderOptInAt;

  @Column(name = "last_daily_reminder_at")
  private Instant lastDailyReminderAt;

  @Column(name = "daily_reminder_hour_local")
  private Integer dailyReminderHourLocal;

  @Column(name = "daily_reminder_minute_local")
  private Integer dailyReminderMinuteLocal;

  @Column(name = "marketing_opt_out", nullable = false)
  private boolean marketingOptOut;

  @Column(name = "marketing_opt_out_at")
  private Instant marketingOptOutAt;

  @Column(name = "hidden_at")
  private Instant hiddenAt;

  @Column(name = "referral_code", length = 32)
  private String referralCode;

  @Column(name = "completed_order_count", nullable = false)
  private int completedOrderCount;

  @Column(name = "first_order_at")
  private Instant firstOrderAt;

  @Column(name = "context_checkpoint_at")
  private Instant contextCheckpointAt;

  @Column(name = "owner_last_read_at")
  private Instant ownerLastReadAt;

  /** When the counterpart last CALLED us on WhatsApp. Opens the same 24h customer service window
   *  an inbound message does — see Conversation#recordInboundCall. */
  @Column(name = "last_inbound_call_at")
  private Instant lastInboundCallAt;

  @Column(name = "paused_by_contact", nullable = false)
  private boolean pausedByContact;

  @Column(name = "channel", nullable = false, length = 16)
  private String channel = "WHATSAPP";

  @Column(name = "kind", nullable = false, length = 16)
  private String kind = "CUSTOMER";

  @Column(name = "external_username", length = 64)
  private String externalUsername;

  @Column(name = "contact_name", length = 191)
  private String contactName;

  // Weekly meal-plan subscription, one JSON value (same native-JSON idiom as bots.surveys).
  // Null = the customer never engaged with the planner.
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "meal_planner", columnDefinition = "jsonb")
  private MealPlannerSettings mealPlanner;

  // Per-customer facts (CustomerMemory), one JSON value. Null = the bot knows nothing yet.
  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "customer_memory", columnDefinition = "jsonb")
  private CustomerMemory customerMemory;

  @Column(name = "supervisor_note", length = 500)
  private String supervisorNote;

  @Column(name = "supervisor_note_at")
  private Instant supervisorNoteAt;

  @Column(name = "flag_reason", length = 200)
  private String flagReason;

  @Column(name = "flagged_at")
  private Instant flaggedAt;

  @Column(name = "owner_read_at")
  private Instant ownerReadAt;

  /** Written only by the compare-and-set claim, never by a full-row save. */
  @Column(name = "owner_greeted_at")
  private Instant ownerGreetedAt;

  protected ConversationJpaEntity() {}

  public ConversationJpaEntity(String id, String botId, String whatsappJid, Instant createdAt) {
    this.id = id;
    this.botId = botId;
    this.whatsappJid = whatsappJid;
    this.createdAt = createdAt;
    this.updatedAt = createdAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getWhatsappJid() { return whatsappJid; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
  public Instant getBotPausedAt() { return botPausedAt; }
  public String getDisplayPhone() { return displayPhone; }
  public boolean isDailyReminderOptIn() { return dailyReminderOptIn; }
  public Instant getDailyReminderOptInAt() { return dailyReminderOptInAt; }
  public Instant getLastDailyReminderAt() { return lastDailyReminderAt; }
  public Integer getDailyReminderHourLocal() { return dailyReminderHourLocal; }
  public Integer getDailyReminderMinuteLocal() { return dailyReminderMinuteLocal; }
  public boolean isMarketingOptOut() { return marketingOptOut; }
  public Instant getMarketingOptOutAt() { return marketingOptOutAt; }
  public Instant getHiddenAt() { return hiddenAt; }
  public String getReferralCode() { return referralCode; }
  public int getCompletedOrderCount() { return completedOrderCount; }
  public Instant getFirstOrderAt() { return firstOrderAt; }
  public Instant getContextCheckpointAt() { return contextCheckpointAt; }
  public Instant getOwnerLastReadAt() { return ownerLastReadAt; }
  public Instant getLastInboundCallAt() { return lastInboundCallAt; }
  public boolean isPausedByContact() { return pausedByContact; }
  public String getChannel() { return channel; }
  public String getKind() { return kind; }
  public String getExternalUsername() { return externalUsername; }
  public String getContactName() { return contactName; }
  public MealPlannerSettings getMealPlanner() { return mealPlanner; }
  public CustomerMemory getCustomerMemory() { return customerMemory; }

  public String getSupervisorNote() { return supervisorNote; }
  public Instant getSupervisorNoteAt() { return supervisorNoteAt; }
  public String getFlagReason() { return flagReason; }
  public Instant getFlaggedAt() { return flaggedAt; }
  public Instant getOwnerReadAt() { return ownerReadAt; }
  public void setSupervisorNote(String v) { this.supervisorNote = v; }
  public void setSupervisorNoteAt(Instant v) { this.supervisorNoteAt = v; }
  public void setFlagReason(String v) { this.flagReason = v; }
  public void setFlaggedAt(Instant v) { this.flaggedAt = v; }
  public void setOwnerReadAt(Instant v) { this.ownerReadAt = v; }

  public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
  public void setBotPausedAt(Instant botPausedAt) { this.botPausedAt = botPausedAt; }
  public void setDisplayPhone(String displayPhone) { this.displayPhone = displayPhone; }
  public void setDailyReminderOptIn(boolean v) { this.dailyReminderOptIn = v; }
  public void setDailyReminderOptInAt(Instant v) { this.dailyReminderOptInAt = v; }
  public void setLastDailyReminderAt(Instant v) { this.lastDailyReminderAt = v; }
  public void setDailyReminderHourLocal(Integer v) { this.dailyReminderHourLocal = v; }
  public void setDailyReminderMinuteLocal(Integer v) { this.dailyReminderMinuteLocal = v; }
  public void setMarketingOptOut(boolean v) { this.marketingOptOut = v; }
  public void setMarketingOptOutAt(Instant v) { this.marketingOptOutAt = v; }
  public void setHiddenAt(Instant v) { this.hiddenAt = v; }
  public void setReferralCode(String v) { this.referralCode = v; }
  public void setCompletedOrderCount(int v) { this.completedOrderCount = v; }
  public void setFirstOrderAt(Instant v) { this.firstOrderAt = v; }
  public void setContextCheckpointAt(Instant v) { this.contextCheckpointAt = v; }
  public void setOwnerLastReadAt(Instant v) { this.ownerLastReadAt = v; }
  public void setLastInboundCallAt(Instant v) { this.lastInboundCallAt = v; }
  public void setPausedByContact(boolean v) { this.pausedByContact = v; }
  public void setChannel(String v) { this.channel = v; }
  public void setKind(String v) { this.kind = v; }
  public void setExternalUsername(String v) { this.externalUsername = v; }
  public void setContactName(String v) { this.contactName = v; }
  public void setMealPlanner(MealPlannerSettings v) { this.mealPlanner = v; }
  public void setCustomerMemory(CustomerMemory v) { this.customerMemory = v; }
}
