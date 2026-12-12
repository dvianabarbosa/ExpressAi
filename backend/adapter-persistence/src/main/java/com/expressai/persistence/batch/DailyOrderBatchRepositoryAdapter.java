package com.expressai.persistence.batch;

import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyOrderBatchId;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class DailyOrderBatchRepositoryAdapter implements DailyOrderBatchRepository {

  private final JpaDailyOrderBatchRepository jpa;

  public DailyOrderBatchRepositoryAdapter(JpaDailyOrderBatchRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public DailyOrderBatch save(DailyOrderBatch batch) {
    DailyOrderBatchJpaEntity row = jpa.findById(batch.id().value())
        .orElseGet(() -> new DailyOrderBatchJpaEntity(
            batch.id().value(),
            batch.botId().value(),
            batch.serviceDate(),
            batch.totalRations(),
            batch.minRations(),
            batch.opened(),
            batch.decisionPending(),
            batch.decidedAt().orElse(null),
            batch.settledAt()));
    row.setOpened(batch.opened());
    row.setDecisionPending(batch.decisionPending());
    row.setDecidedAt(batch.decidedAt().orElse(null));
    jpa.save(row);
    return batch;
  }

  @Override
  public Optional<DailyOrderBatch> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate) {
    return jpa.findByBotIdAndServiceDate(botId.value(), serviceDate)
        .map(DailyOrderBatchRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<DailyOrderBatch> findLatestDecisionPendingByBotId(BotId botId) {
    return jpa.findFirstByBotIdAndDecisionPendingTrueOrderByServiceDateDesc(botId.value())
        .map(DailyOrderBatchRepositoryAdapter::toDomain);
  }

  private static DailyOrderBatch toDomain(DailyOrderBatchJpaEntity row) {
    return DailyOrderBatch.rehydrate(
        DailyOrderBatchId.of(row.getId()),
        BotId.of(row.getBotId()),
        row.getServiceDate(),
        row.getTotalRations(),
        row.getMinRations(),
        row.isOpened(),
        row.isDecisionPending(),
        row.getDecidedAt(),
        row.getSettledAt());
  }
}
