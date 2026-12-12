package com.expressai.persistence.appointment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "appointments")
public class AppointmentJpaEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private String id;

  @Column(name = "bot_id", nullable = false)
  private String botId;

  @Column(name = "conversation_id", nullable = false)
  private String conversationId;

  @Column(name = "appointment_at", nullable = false)
  private Instant appointmentAt;

  @Column(name = "summary", nullable = false, columnDefinition = "text")
  private String summary;

  @Column(name = "status", nullable = false, length = 16)
  private String status;

  @Column(name = "calendar_event_id", length = 256)
  private String calendarEventId;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "reminded_at")
  private Instant remindedAt;

  protected AppointmentJpaEntity() {}

  public AppointmentJpaEntity(
      String id,
      String botId,
      String conversationId,
      Instant appointmentAt,
      String summary,
      String status,
      String calendarEventId,
      Instant createdAt,
      Instant remindedAt) {
    this.id = id;
    this.botId = botId;
    this.conversationId = conversationId;
    this.appointmentAt = appointmentAt;
    this.summary = summary;
    this.status = status;
    this.calendarEventId = calendarEventId;
    this.createdAt = createdAt;
    this.remindedAt = remindedAt;
  }

  public String getId() { return id; }
  public String getBotId() { return botId; }
  public String getConversationId() { return conversationId; }
  public Instant getAppointmentAt() { return appointmentAt; }
  public String getSummary() { return summary; }
  public String getStatus() { return status; }
  public String getCalendarEventId() { return calendarEventId; }
  public Instant getCreatedAt() { return createdAt; }
  public Instant getRemindedAt() { return remindedAt; }

  public void setStatus(String status) { this.status = status; }

  public void setCalendarEventId(String calendarEventId) { this.calendarEventId = calendarEventId; }

  public void setRemindedAt(Instant remindedAt) { this.remindedAt = remindedAt; }
}
