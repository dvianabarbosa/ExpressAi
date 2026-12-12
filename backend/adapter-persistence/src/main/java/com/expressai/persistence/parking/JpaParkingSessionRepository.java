package com.expressai.persistence.parking;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaParkingSessionRepository
    extends JpaRepository<ParkingSessionJpaEntity, String> {

  Optional<ParkingSessionJpaEntity> findFirstByBotIdAndPhoneOrderByCreatedAtDesc(
      String botId, String phone);
}
