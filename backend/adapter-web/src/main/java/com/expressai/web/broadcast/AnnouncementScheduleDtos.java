package com.expressai.web.broadcast;

import com.expressai.application.port.in.ManageAnnouncementSchedulesUseCase.Draft;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.id.ConversationId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Locale;

/** Request/response DTOs for the recurring announcement-schedule endpoints. */
public final class AnnouncementScheduleDtos {

  private AnnouncementScheduleDtos() {}

  /** Create/update submission. {@code sendDays} holds {@link DayOfWeek} names (MONDAY..SUNDAY);
   *  an empty {@code recipientConversationIds} means "every contact still opted in". */
  public record SaveAnnouncementScheduleRequest(
      @NotBlank String name,
      @NotBlank String templateName,
      @NotBlank String language,
      List<String> headerParams,
      List<String> bodyParams,
      List<String> quickReplyPayloads,
      List<String> recipientConversationIds,
      @NotEmpty List<String> sendDays,
      int sendHour,
      int sendMinute,
      @NotBlank String timezone,
      boolean enabled) {

    public Draft toDraft() {
      List<ConversationId> recipients =
          (recipientConversationIds == null ? List.<String>of() : recipientConversationIds)
              .stream().map(ConversationId::of).toList();
      return new Draft(
          name, templateName, language,
          headerParams == null ? List.of() : headerParams,
          bodyParams == null ? List.of() : bodyParams,
          quickReplyPayloads == null ? List.of() : quickReplyPayloads,
          recipients,
          java.util.Set.copyOf(sendDays.stream()
              .map(SaveAnnouncementScheduleRequest::parseDay)
              .toList()),
          sendHour, sendMinute, timezone, enabled);
    }

    private static DayOfWeek parseDay(String day) {
      try {
        return DayOfWeek.valueOf(day.trim().toUpperCase(Locale.ROOT));
      } catch (RuntimeException ex) {
        throw new IllegalArgumentException("unknown send day: " + day);
      }
    }
  }

  public record AnnouncementScheduleResponse(
      String id,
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
      String lastSentDate,
      String createdAt) {

    public static AnnouncementScheduleResponse from(AnnouncementSchedule s) {
      return new AnnouncementScheduleResponse(
          s.id().value(),
          s.name(),
          s.templateName(),
          s.language(),
          s.headerParams(),
          s.bodyParams(),
          s.quickReplyPayloads(),
          s.recipientConversationIds().stream().map(ConversationId::value).toList(),
          s.sendDays().stream().sorted().map(DayOfWeek::name).toList(),
          s.sendHour(),
          s.sendMinute(),
          s.timezone(),
          s.enabled(),
          s.lastSentDate() == null ? null : s.lastSentDate().toString(),
          s.createdAt().toString());
    }
  }
}
