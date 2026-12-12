package com.expressai.application.port.in;

import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.UserId;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Lists, creates, edits and deletes a bot's recurring announcement schedules (the Scheduled
 *  announcements automation panel). Gated by {@code SCHEDULED_ANNOUNCEMENTS}: the capability is
 *  checked on every mutation so a revoked bot keeps its rows but can no longer manage or run them.
 *  The draft's field validation (days non-empty, hour/minute ranges, known timezone) lives on the
 *  {@link AnnouncementSchedule} domain entity. */
public interface ManageAnnouncementSchedulesUseCase {

  List<AnnouncementSchedule> list(Query query);

  AnnouncementSchedule create(CreateCommand command);

  AnnouncementSchedule update(UpdateCommand command);

  void delete(DeleteCommand command);

  record Query(UserId requesterId, BotId botId) {

    public Query {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  /** Owner-editable values of one schedule. An empty {@code recipientConversationIds} means
   *  "every contact still opted in at send time". */
  record Draft(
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
      boolean enabled) {}

  record CreateCommand(UserId requesterId, BotId botId, Draft draft) {

    public CreateCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(draft, "draft");
    }
  }

  record UpdateCommand(
      UserId requesterId, BotId botId, AnnouncementScheduleId scheduleId, Draft draft) {

    public UpdateCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(scheduleId, "scheduleId");
      Objects.requireNonNull(draft, "draft");
    }
  }

  record DeleteCommand(UserId requesterId, BotId botId, AnnouncementScheduleId scheduleId) {

    public DeleteCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(scheduleId, "scheduleId");
    }
  }
}
