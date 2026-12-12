package com.expressai.persistence.announcementschedule;

import com.expressai.persistence.broadcast.StringListJsonConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Entity
@Table(name = "announcement_schedules")
public class AnnouncementScheduleJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "name", nullable = false)
  private String name;

  @Column(name = "template_name", nullable = false)
  private String templateName;

  @Column(name = "language", nullable = false)
  private String language;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "header_params", columnDefinition = "text")
  private List<String> headerParams;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "body_params", columnDefinition = "text")
  private List<String> bodyParams;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "quick_reply_payloads", columnDefinition = "text")
  private List<String> quickReplyPayloads;

  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "recipient_conversation_ids", columnDefinition = "text")
  private List<String> recipientConversationIds;

  /** JSON list of {@link java.time.DayOfWeek} names. */
  @Convert(converter = StringListJsonConverter.class)
  @Column(name = "send_days", columnDefinition = "text", nullable = false)
  private List<String> sendDays;

  @Column(name = "send_hour", nullable = false)
  private int sendHour;

  @Column(name = "send_minute", nullable = false)
  private int sendMinute;

  @Column(name = "timezone", nullable = false)
  private String timezone;

  @Column(name = "enabled", nullable = false)
  private boolean enabled;

  @Column(name = "last_sent_date")
  private LocalDate lastSentDate;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected AnnouncementScheduleJpaEntity() {}

  public AnnouncementScheduleJpaEntity(
      String id,
      String botId,
      String name,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<String> recipientConversationIds,
      List<String> sendDays,
      int sendHour,
      int sendMinute,
      String timezone,
      boolean enabled,
      LocalDate lastSentDate,
      Instant createdAt,
      Instant updatedAt) {
    this.id = id;
    this.botId = botId;
    this.name = name;
    this.templateName = templateName;
    this.language = language;
    this.headerParams = headerParams;
    this.bodyParams = bodyParams;
    this.quickReplyPayloads = quickReplyPayloads;
    this.recipientConversationIds = recipientConversationIds;
    this.sendDays = sendDays;
    this.sendHour = sendHour;
    this.sendMinute = sendMinute;
    this.timezone = timezone;
    this.enabled = enabled;
    this.lastSentDate = lastSentDate;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getName() { return name; }
  public String getTemplateName() { return templateName; }
  public String getLanguage() { return language; }
  public List<String> getHeaderParams() { return headerParams == null ? List.of() : headerParams; }
  public List<String> getBodyParams() { return bodyParams == null ? List.of() : bodyParams; }
  public List<String> getQuickReplyPayloads() {
    return quickReplyPayloads == null ? List.of() : quickReplyPayloads;
  }
  public List<String> getRecipientConversationIds() {
    return recipientConversationIds == null ? List.of() : recipientConversationIds;
  }
  public List<String> getSendDays() { return sendDays == null ? List.of() : sendDays; }
  public int getSendHour() { return sendHour; }
  public int getSendMinute() { return sendMinute; }
  public String getTimezone() { return timezone; }
  public boolean isEnabled() { return enabled; }
  public LocalDate getLastSentDate() { return lastSentDate; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getUpdatedAt() { return updatedAt; }
}
