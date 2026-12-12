package com.expressai.domain.entity;

import com.expressai.domain.enums.AppointmentStatus;
import com.expressai.domain.id.AppointmentId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A future customer event booked in chat — a food delivery, a doctor's visit, any dated service.
 *  Generalist by design: {@code summary} is free text and the entity carries no vertical-specific
 *  fields. Unlike {@link OneShotReminder} (which stores the reminder's fire time), an appointment
 *  stores the EVENT time; the scheduler derives when to remind from the bot's configured lead
 *  time, so the owner can change the lead without rewriting rows and the reminder can say
 *  "tomorrow at 10:00" from the authoritative event time.
 *
 *  <p>{@code calendarEventId} is set when the booking was mirrored to the owner's Google Calendar
 *  — a best-effort, write-only courtesy copy. The internal row is always the source of truth for
 *  reminders (the owner's calendar cannot map an event back to a conversation). */
public final class Appointment {

  /** Longest bookable horizon. Wide enough for "doctor in two months"; short enough to make an
   *  accidental far-future resolution by the model ('2027' instead of 'tomorrow') an error. */
  public static final int MAX_DAYS_AHEAD = 365;

  private final AppointmentId id;
  private final BotId botId;
  private final ConversationId conversationId;
  private final Instant appointmentAt;
  private final String summary;
  private AppointmentStatus status;
  private String calendarEventId;
  private final Instant createdAt;
  private Instant remindedAt;

  private Appointment(
      AppointmentId id,
      BotId botId,
      ConversationId conversationId,
      Instant appointmentAt,
      String summary,
      AppointmentStatus status,
      String calendarEventId,
      Instant createdAt,
      Instant remindedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
    this.appointmentAt = Objects.requireNonNull(appointmentAt, "appointmentAt");
    this.summary = requireNonBlank(summary, "summary");
    this.status = Objects.requireNonNull(status, "status");
    this.calendarEventId =
        (calendarEventId == null || calendarEventId.isBlank()) ? null : calendarEventId;
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.remindedAt = remindedAt;
  }

  public static Appointment create(
      AppointmentId id,
      BotId botId,
      ConversationId conversationId,
      Instant appointmentAt,
      String summary,
      Instant now) {
    if (!appointmentAt.isAfter(now)) {
      throw new IllegalArgumentException("appointmentAt must be in the future");
    }
    if (appointmentAt.isAfter(now.plusSeconds((long) MAX_DAYS_AHEAD * 86400L))) {
      throw new IllegalArgumentException(
          "appointmentAt must be within " + MAX_DAYS_AHEAD + " days");
    }
    return new Appointment(
        id, botId, conversationId, appointmentAt, summary,
        AppointmentStatus.SCHEDULED, null, now, null);
  }

  public static Appointment rehydrate(
      AppointmentId id,
      BotId botId,
      ConversationId conversationId,
      Instant appointmentAt,
      String summary,
      AppointmentStatus status,
      String calendarEventId,
      Instant createdAt,
      Instant remindedAt) {
    return new Appointment(
        id, botId, conversationId, appointmentAt, summary, status, calendarEventId, createdAt,
        remindedAt);
  }

  /** Claims the reminder. The scheduler calls this BEFORE dispatching (claim-before-send): a
   *  crash mid-send drops one reminder instead of double-texting the customer on retry. */
  public void markReminded(Instant now) {
    Objects.requireNonNull(now, "now");
    if (status != AppointmentStatus.SCHEDULED) {
      throw new IllegalStateException("appointment is " + status + ", cannot mark reminded");
    }
    this.status = AppointmentStatus.REMINDED;
    this.remindedAt = now;
  }

  public void cancel() {
    if (status == AppointmentStatus.CANCELLED) {
      return;
    }
    this.status = AppointmentStatus.CANCELLED;
  }

  /** Records the owner-calendar mirror of this booking. Best-effort metadata only — reminders
   *  never read the calendar back. */
  public void attachCalendarEvent(String eventId) {
    this.calendarEventId = (eventId == null || eventId.isBlank()) ? null : eventId;
  }

  /** When the pre-appointment reminder becomes due for the given lead time. */
  public Instant reminderDueAt(int leadHours) {
    return appointmentAt.minusSeconds(leadHours * 3600L);
  }

  public AppointmentId id() { return id; }
  public BotId botId() { return botId; }
  public ConversationId conversationId() { return conversationId; }
  public Instant appointmentAt() { return appointmentAt; }
  public String summary() { return summary; }
  public AppointmentStatus status() { return status; }
  public Optional<String> calendarEventId() { return Optional.ofNullable(calendarEventId); }
  public Instant createdAt() { return createdAt; }
  public Optional<Instant> remindedAt() { return Optional.ofNullable(remindedAt); }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }
}
