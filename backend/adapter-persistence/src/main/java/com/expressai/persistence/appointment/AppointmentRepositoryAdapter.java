package com.expressai.persistence.appointment;

import com.expressai.application.port.out.AppointmentRepository;
import com.expressai.domain.entity.Appointment;
import com.expressai.domain.enums.AppointmentStatus;
import com.expressai.domain.id.AppointmentId;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class AppointmentRepositoryAdapter implements AppointmentRepository {

  private final JpaAppointmentRepository jpa;

  public AppointmentRepositoryAdapter(JpaAppointmentRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Appointment save(Appointment appointment) {
    AppointmentJpaEntity row = jpa.findById(appointment.id().value())
        .orElseGet(() -> new AppointmentJpaEntity(
            appointment.id().value(),
            appointment.botId().value(),
            appointment.conversationId().value(),
            appointment.appointmentAt(),
            appointment.summary(),
            appointment.status().name(),
            appointment.calendarEventId().orElse(null),
            appointment.createdAt(),
            appointment.remindedAt().orElse(null)));
    row.setStatus(appointment.status().name());
    row.setCalendarEventId(appointment.calendarEventId().orElse(null));
    row.setRemindedAt(appointment.remindedAt().orElse(null));
    jpa.save(row);
    return appointment;
  }

  @Override
  public Optional<Appointment> findById(AppointmentId id) {
    return jpa.findById(id.value()).map(AppointmentRepositoryAdapter::toDomain);
  }

  @Override
  public List<Appointment> findScheduledWithin(Instant horizon) {
    return jpa
        .findByStatusAndAppointmentAtLessThanEqualOrderByAppointmentAtAsc(
            AppointmentStatus.SCHEDULED.name(), horizon)
        .stream()
        .map(AppointmentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Appointment> findByBotId(BotId botId) {
    return jpa.findByBotIdOrderByAppointmentAtAsc(botId.value()).stream()
        .map(AppointmentRepositoryAdapter::toDomain)
        .toList();
  }

  private static Appointment toDomain(AppointmentJpaEntity row) {
    return Appointment.rehydrate(
        AppointmentId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getAppointmentAt(),
        row.getSummary(),
        AppointmentStatus.valueOf(row.getStatus()),
        row.getCalendarEventId(),
        row.getCreatedAt(),
        row.getRemindedAt());
  }
}
