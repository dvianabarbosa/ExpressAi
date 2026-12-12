package com.expressai.persistence.announcementschedule;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAnnouncementScheduleRepository
    extends JpaRepository<AnnouncementScheduleJpaEntity, String> {

  List<AnnouncementScheduleJpaEntity> findByBotIdOrderByCreatedAtAsc(String botId);

  List<AnnouncementScheduleJpaEntity> findByEnabledTrue();
}
