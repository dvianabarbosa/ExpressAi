package com.expressai.persistence.parking;

import com.expressai.application.port.out.ParkingSessionRepository;
import com.expressai.domain.entity.ParkingSession;
import com.expressai.domain.enums.ParkingSessionStatus;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.ParkingSessionId;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ParkingSessionRepositoryAdapter implements ParkingSessionRepository {

  private final JpaParkingSessionRepository jpa;

  public ParkingSessionRepositoryAdapter(JpaParkingSessionRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public ParkingSession save(ParkingSession session) {
    ParkingSessionJpaEntity row = jpa.findById(session.id().value())
        .orElseGet(() -> new ParkingSessionJpaEntity(
            session.id().value(),
            session.botId().value(),
            session.conversationId().value(),
            session.phone(),
            session.plate().orElse(null),
            session.minutes(),
            session.tarifa(),
            session.priceCents(),
            session.status().name(),
            session.createdAt(),
            session.updatedAt()));
    row.setPlate(session.plate().orElse(null));
    row.setStatus(session.status().name());
    row.setUpdatedAt(session.updatedAt());
    jpa.save(row);
    return session;
  }

  @Override
  public Optional<ParkingSession> findLatestByBotAndPhone(BotId botId, String phone) {
    return jpa.findFirstByBotIdAndPhoneOrderByCreatedAtDesc(botId.value(), phone)
        .map(ParkingSessionRepositoryAdapter::toDomain);
  }

  private static ParkingSession toDomain(ParkingSessionJpaEntity row) {
    return ParkingSession.rehydrate(
        ParkingSessionId.of(row.getId()),
        BotId.of(row.getBotId()),
        ConversationId.of(row.getConversationId()),
        row.getPhone(),
        row.getPlate(),
        row.getMinutes(),
        row.getTarifa(),
        row.getPriceCents(),
        ParkingSessionStatus.valueOf(row.getStatus()),
        row.getCreatedAt(),
        row.getUpdatedAt());
  }
}
