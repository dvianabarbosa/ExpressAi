package com.expressai.persistence.batch;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaDailyOrderBatchRepository extends JpaRepository<DailyOrderBatchJpaEntity, String> {

  Optional<DailyOrderBatchJpaEntity> findByBotIdAndServiceDate(String botId, LocalDate serviceDate);

  Optional<DailyOrderBatchJpaEntity> findFirstByBotIdAndDecisionPendingTrueOrderByServiceDateDesc(
      String botId);
}
