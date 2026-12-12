package com.expressai.persistence.appointment;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAppointmentRepository extends JpaRepository<AppointmentJpaEntity, String> {

  List<AppointmentJpaEntity> findByStatusAndAppointmentAtLessThanEqualOrderByAppointmentAtAsc(
      String status, Instant horizon);

  List<AppointmentJpaEntity> findByBotIdOrderByAppointmentAtAsc(String botId);
}
