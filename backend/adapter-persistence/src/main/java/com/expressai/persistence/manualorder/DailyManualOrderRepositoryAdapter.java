package com.expressai.persistence.manualorder;

import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.domain.entity.DailyManualOrder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyManualOrderId;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class DailyManualOrderRepositoryAdapter implements DailyManualOrderRepository {

  private final JpaDailyManualOrderRepository jpa;

  public DailyManualOrderRepositoryAdapter(JpaDailyManualOrderRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public DailyManualOrder save(DailyManualOrder order) {
    jpa.save(new DailyManualOrderJpaEntity(
        order.id().value(),
        order.botId().value(),
        order.serviceDate(),
        order.rations(),
        order.note().orElse(null),
        order.createdAt()));
    return order;
  }

  @Override
  public Optional<DailyManualOrder> findById(DailyManualOrderId id) {
    return jpa.findById(id.value()).map(DailyManualOrderRepositoryAdapter::toDomain);
  }

  @Override
  public List<DailyManualOrder> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.findByBotIdAndServiceDateOrderByCreatedAtDesc(botId.value(), serviceDate).stream()
        .map(DailyManualOrderRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public int sumRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.sumRationsByBotIdAndServiceDate(botId.value(), serviceDate);
  }

  @Override
  public void deleteById(DailyManualOrderId id) {
    jpa.deleteById(id.value());
  }

  private static DailyManualOrder toDomain(DailyManualOrderJpaEntity row) {
    return DailyManualOrder.rehydrate(
        DailyManualOrderId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getServiceDate(),
        row.getRations(),
        row.getNote(),
        row.getCreatedAt());
  }
}
