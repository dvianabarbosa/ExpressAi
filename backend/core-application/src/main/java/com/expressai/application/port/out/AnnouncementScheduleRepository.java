package com.expressai.application.port.out;

import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import java.util.List;
import java.util.Optional;

/** Persistence port for {@link AnnouncementSchedule} recurring announcement configs. */
public interface AnnouncementScheduleRepository {

  AnnouncementSchedule save(AnnouncementSchedule schedule);

  Optional<AnnouncementSchedule> findById(AnnouncementScheduleId id);

  /** A bot's schedules, oldest first (stable panel order). */
  List<AnnouncementSchedule> findByBotId(BotId botId);

  /** Every enabled schedule across all bots — the scheduler tick's work list. */
  List<AnnouncementSchedule> findAllEnabled();

  /** No-op if the schedule does not exist. */
  void delete(AnnouncementScheduleId id);
}
