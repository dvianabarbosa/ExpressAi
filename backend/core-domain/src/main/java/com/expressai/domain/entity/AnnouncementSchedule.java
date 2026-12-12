package com.expressai.domain.entity;

import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A recurring announcement: the automatic counterpart of the one-off "send announcement" campaign.
 * The owner fixes the template (with its variable values), the audience and a local-time schedule —
 * which days of the week and at what time the blast may go out. The scheduler tick dispatches a due
 * schedule through the same recorded {@link Broadcast} path as a manual send, so marketing opt-outs
 * are honoured and every run gets a per-recipient delivery report.
 *
 * <p>An empty {@link #recipientConversationIds()} means "every contact still opted in at send
 * time"; a non-empty list pins the audience to the owner's selection (opted-out or hidden contacts
 * in it are still skipped at send time). {@link #lastSentDate()} — the schedule's local day of the
 * last dispatch — is the idempotency guard: the coarse scheduler tick may fire many times past the
 * configured time, but a schedule is due at most once per local day.
 */
public final class AnnouncementSchedule {

  private final AnnouncementScheduleId id;
  private final BotId botId;
  private String name;
  private String templateName;
  private String language;
  private List<String> headerParams;
  private List<String> bodyParams;
  private List<String> quickReplyPayloads;
  private List<ConversationId> recipientConversationIds;
  private Set<DayOfWeek> sendDays;
  private int sendHour;
  private int sendMinute;
  private String timezone;
  private boolean enabled;
  private LocalDate lastSentDate;
  private final Instant createdAt;
  private Instant updatedAt;

  private AnnouncementSchedule(
      AnnouncementScheduleId id, BotId botId, Instant createdAt, Instant updatedAt) {
    this.id = Objects.requireNonNull(id, "id");
    this.botId = Objects.requireNonNull(botId, "botId");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  public static AnnouncementSchedule create(
      AnnouncementScheduleId id,
      BotId botId,
      String name,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<ConversationId> recipientConversationIds,
      Set<DayOfWeek> sendDays,
      int sendHour,
      int sendMinute,
      String timezone,
      boolean enabled,
      Instant now) {
    AnnouncementSchedule schedule = new AnnouncementSchedule(id, botId, now, now);
    schedule.applyValues(name, templateName, language, headerParams, bodyParams,
        quickReplyPayloads, recipientConversationIds, sendDays, sendHour, sendMinute, timezone,
        enabled, now);
    return schedule;
  }

  /** Factory used by repositories to rebuild a persisted schedule. */
  public static AnnouncementSchedule rehydrate(
      AnnouncementScheduleId id,
      BotId botId,
      String name,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<ConversationId> recipientConversationIds,
      Set<DayOfWeek> sendDays,
      int sendHour,
      int sendMinute,
      String timezone,
      boolean enabled,
      LocalDate lastSentDate,
      Instant createdAt,
      Instant updatedAt) {
    AnnouncementSchedule schedule = new AnnouncementSchedule(id, botId, createdAt, updatedAt);
    schedule.applyValues(name, templateName, language, headerParams, bodyParams,
        quickReplyPayloads, recipientConversationIds, sendDays, sendHour, sendMinute, timezone,
        enabled, updatedAt);
    schedule.lastSentDate = lastSentDate;
    return schedule;
  }

  /** Replaces every owner-editable value; the schedule's identity and send history are kept. */
  public void update(
      String name,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<ConversationId> recipientConversationIds,
      Set<DayOfWeek> sendDays,
      int sendHour,
      int sendMinute,
      String timezone,
      boolean enabled,
      Instant now) {
    applyValues(name, templateName, language, headerParams, bodyParams, quickReplyPayloads,
        recipientConversationIds, sendDays, sendHour, sendMinute, timezone, enabled, now);
  }

  private void applyValues(
      String name,
      String templateName,
      String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<ConversationId> recipientConversationIds,
      Set<DayOfWeek> sendDays,
      int sendHour,
      int sendMinute,
      String timezone,
      boolean enabled,
      Instant now) {
    this.name = requireNonBlank(name, "name");
    this.templateName = requireNonBlank(templateName, "templateName");
    this.language = requireNonBlank(language, "language");
    this.headerParams = List.copyOf(headerParams == null ? List.of() : headerParams);
    this.bodyParams = List.copyOf(bodyParams == null ? List.of() : bodyParams);
    this.quickReplyPayloads =
        List.copyOf(quickReplyPayloads == null ? List.of() : quickReplyPayloads);
    this.recipientConversationIds =
        List.copyOf(recipientConversationIds == null ? List.of() : recipientConversationIds);
    if (sendDays == null || sendDays.isEmpty()) {
      throw new IllegalArgumentException("at least one send day is required");
    }
    this.sendDays = Set.copyOf(EnumSet.copyOf(sendDays));
    if (sendHour < 0 || sendHour > 23) {
      throw new IllegalArgumentException("sendHour must be between 0 and 23");
    }
    if (sendMinute < 0 || sendMinute > 59) {
      throw new IllegalArgumentException("sendMinute must be between 0 and 59");
    }
    this.sendHour = sendHour;
    this.sendMinute = sendMinute;
    this.timezone = requireValidZone(timezone);
    this.enabled = enabled;
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  /** Whether the schedule should fire now (local wall clock of {@link #timezone()}): enabled, an
   *  allowed weekday, past the configured time, and not already dispatched this local day. */
  public boolean isDueAt(ZonedDateTime localNow) {
    if (!enabled) return false;
    if (!sendDays.contains(localNow.getDayOfWeek())) return false;
    if (localNow.toLocalTime().isBefore(LocalTime.of(sendHour, sendMinute))) return false;
    return lastSentDate == null || lastSentDate.isBefore(localNow.toLocalDate());
  }

  /** Records a dispatch on the schedule's local day — the at-most-once-per-day claim. */
  public void markSent(LocalDate localDay, Instant now) {
    this.lastSentDate = Objects.requireNonNull(localDay, "localDay");
    this.updatedAt = Objects.requireNonNull(now, "now");
  }

  public ZoneId zoneId() {
    return ZoneId.of(timezone);
  }

  public AnnouncementScheduleId id() { return id; }
  public BotId botId() { return botId; }
  public String name() { return name; }
  public String templateName() { return templateName; }
  public String language() { return language; }
  public List<String> headerParams() { return headerParams; }
  public List<String> bodyParams() { return bodyParams; }
  public List<String> quickReplyPayloads() { return quickReplyPayloads; }
  public List<ConversationId> recipientConversationIds() { return recipientConversationIds; }
  public Set<DayOfWeek> sendDays() { return sendDays; }
  public int sendHour() { return sendHour; }
  public int sendMinute() { return sendMinute; }
  public String timezone() { return timezone; }
  public boolean enabled() { return enabled; }
  public LocalDate lastSentDate() { return lastSentDate; }
  public Instant createdAt() { return createdAt; }
  public Instant updatedAt() { return updatedAt; }

  private static String requireNonBlank(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return value;
  }

  private static String requireValidZone(String timezone) {
    requireNonBlank(timezone, "timezone");
    try {
      ZoneId.of(timezone);
    } catch (RuntimeException ex) {
      throw new IllegalArgumentException("unknown timezone: " + timezone);
    }
    return timezone;
  }
}
