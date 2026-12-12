package com.expressai.application.port.out;

import com.expressai.domain.entity.Appointment;
import com.expressai.domain.id.AppointmentId;
import com.expressai.domain.id.BotId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository {

  Appointment save(Appointment appointment);

  Optional<Appointment> findById(AppointmentId id);

  /** SCHEDULED appointments whose event time is at or before {@code horizon}, soonest first. The
   *  scheduler calls this each tick with {@code now + max lead time}; whether each one is actually
   *  due depends on its bot's configured lead, which the service checks per row (keeps the query
   *  bot-agnostic while letting owners change the lead without rewriting rows). */
  List<Appointment> findScheduledWithin(Instant horizon);

  /** All appointments on one bot, soonest-first (public API "appointments" resource). */
  List<Appointment> findByBotId(BotId botId);
}
