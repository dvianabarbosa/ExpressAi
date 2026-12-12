package com.expressai.persistence.announcementschedule;

import com.expressai.application.port.out.AnnouncementScheduleRepository;
import com.expressai.domain.entity.AnnouncementSchedule;
import com.expressai.domain.id.AnnouncementScheduleId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AnnouncementScheduleRepositoryAdapter implements AnnouncementScheduleRepository {

  private final JpaAnnouncementScheduleRepository jpa;

  public AnnouncementScheduleRepositoryAdapter(JpaAnnouncementScheduleRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  @Transactional
  public AnnouncementSchedule save(AnnouncementSchedule schedule) {
    jpa.save(toEntity(schedule));
    return schedule;
  }

  @Override
  public Optional<AnnouncementSchedule> findById(AnnouncementScheduleId id) {
    return jpa.findById(id.value()).map(AnnouncementScheduleRepositoryAdapter::toDomain);
  }

  @Override
  public List<AnnouncementSchedule> findByBotId(BotId botId) {
    return jpa.findByBotIdOrderByCreatedAtAsc(botId.value()).stream()
        .map(AnnouncementScheduleRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<AnnouncementSchedule> findAllEnabled() {
    return jpa.findByEnabledTrue().stream()
        .map(AnnouncementScheduleRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public void delete(AnnouncementScheduleId id) {
    if (id == null) {
      return;
    }
    jpa.deleteById(id.value());
  }

  private static AnnouncementScheduleJpaEntity toEntity(AnnouncementSchedule s) {
    return new AnnouncementScheduleJpaEntity(
        s.id().value(),
        s.botId().value(),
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
        s.lastSentDate(),
        s.createdAt(),
        s.updatedAt());
  }

  private static AnnouncementSchedule toDomain(AnnouncementScheduleJpaEntity row) {
    Set<DayOfWeek> sendDays = row.getSendDays().stream()
        .map(DayOfWeek::valueOf)
        .collect(Collectors.toSet());
    return AnnouncementSchedule.rehydrate(
        AnnouncementScheduleId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getName(),
        row.getTemplateName(),
        row.getLanguage(),
        row.getHeaderParams(),
        row.getBodyParams(),
        row.getQuickReplyPayloads(),
        row.getRecipientConversationIds().stream().map(ConversationId::of).toList(),
        sendDays,
        row.getSendHour(),
        row.getSendMinute(),
        row.getTimezone(),
        row.isEnabled(),
        row.getLastSentDate(),
        row.getCreatedAt(),
        row.getUpdatedAt());
  }
}
