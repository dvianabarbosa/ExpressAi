package com.expressai.application.port.out;

import com.expressai.domain.entity.ParkingSession;
import com.expressai.domain.id.BotId;
import java.util.Optional;

public interface ParkingSessionRepository {

  ParkingSession save(ParkingSession session);

  /** The customer's most recent session on this bot, any status — used both to complete an
   *  AWAITING_PLATE session when the matrícula arrives and to remember the plate for the next
   *  parking operation (like the operator apps do). */
  Optional<ParkingSession> findLatestByBotAndPhone(BotId botId, String phone);
}
