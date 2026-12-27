package com.expressai.persistence.reminder;

import com.expressai.application.port.out.OneShotReminderRepository;
import com.expressai.domain.entity.OneShotReminder;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.OneShotReminderId;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class OneShotReminderRepositoryAdapter implements OneShotReminderRepository {

  private final JpaOneShotReminderRepository jpa;

  public OneShotReminderRepositoryAdapter(JpaOneShotReminderRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public OneShotReminder save(OneShotReminder reminder) {
    OneShotReminderJpaEntity row = jpa.findById(reminder.id().value())
        .orElseGet(() -> new OneShotReminderJpaEntity(
            reminder.id().value(),
            reminder.conversationId().value(),
            reminder.fireAt(),
            reminder.instruction(),
            reminder.menuDish().orElse(null),
            reminder.createdAt(),
            reminder.firedAt().orElse(null), reminder.forOwner()));
    // fire_at is mutable: a menu-dish reminder may be rescheduled when its dish moves day.
    row.setFireAt(reminder.fireAt());
    row.setFiredAt(reminder.firedAt().orElse(null));
    jpa.save(row);
    return reminder;
  }

  @Override
  public void delete(OneShotReminderId id) {
    jpa.deleteById(id.value());
  }

  @Override
  public void deletePendingByConversation(ConversationId conversationId) {
    jpa.deleteByConversationIdAndFiredAtIsNull(conversationId.value());
  }

  @Override
  public List<OneShotReminder> findDue(Instant asOf) {
    return jpa
        .findByFiredAtIsNullAndFireAtLessThanEqualOrderByFireAtAsc(asOf)
        .stream()
        .map(OneShotReminderRepositoryAdapter::toDomain)
        .toList();
  }

  private static OneShotReminder toDomain(OneShotReminderJpaEntity row) {
    return OneShotReminder.rehydrate(
        OneShotReminderId.of(row.getId()),
        ConversationId.of(row.getConversationId()),
        row.getFireAt(),
        row.getInstruction(),
        row.getMenuDish(),
        row.getCreatedAt(),
        row.getFiredAt(), row.isOwner());
  }
}
