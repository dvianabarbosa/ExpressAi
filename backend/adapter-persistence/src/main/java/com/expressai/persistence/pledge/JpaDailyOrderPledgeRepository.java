package com.expressai.persistence.pledge;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaDailyOrderPledgeRepository
    extends JpaRepository<DailyOrderPledgeJpaEntity, String> {

  Optional<DailyOrderPledgeJpaEntity> findByBotIdAndConversationIdAndServiceDate(
      String botId, String conversationId, LocalDate serviceDate);

  List<DailyOrderPledgeJpaEntity> findByBotIdAndServiceDate(String botId, LocalDate serviceDate);

  @Query("SELECT COALESCE(SUM(p.quantity), 0) FROM DailyOrderPledgeJpaEntity p "
      + "WHERE p.botId = :botId AND p.serviceDate = :serviceDate")
  int sumQuantityByBotIdAndServiceDate(
      @Param("botId") String botId, @Param("serviceDate") LocalDate serviceDate);

  @Query("SELECT COALESCE(SUM(p.paidQuantity), 0) FROM DailyOrderPledgeJpaEntity p "
      + "WHERE p.botId = :botId AND p.serviceDate = :serviceDate")
  int sumPaidQuantityByBotIdAndServiceDate(
      @Param("botId") String botId, @Param("serviceDate") LocalDate serviceDate);
}
