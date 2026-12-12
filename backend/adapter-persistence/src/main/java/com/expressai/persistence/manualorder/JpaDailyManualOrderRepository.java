package com.expressai.persistence.manualorder;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaDailyManualOrderRepository
    extends JpaRepository<DailyManualOrderJpaEntity, String> {

  List<DailyManualOrderJpaEntity> findByBotIdAndServiceDateOrderByCreatedAtDesc(
      String botId, LocalDate serviceDate);

  @Query("SELECT COALESCE(SUM(o.rations), 0) FROM DailyManualOrderJpaEntity o "
      + "WHERE o.botId = :botId AND o.serviceDate = :serviceDate")
  int sumRationsByBotIdAndServiceDate(
      @Param("botId") String botId, @Param("serviceDate") LocalDate serviceDate);
}
