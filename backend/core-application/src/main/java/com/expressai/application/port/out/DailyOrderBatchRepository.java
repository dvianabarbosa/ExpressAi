package com.expressai.application.port.out;

import com.expressai.domain.entity.DailyOrderBatch;
import com.expressai.domain.id.BotId;
import java.time.LocalDate;
import java.util.Optional;

public interface DailyOrderBatchRepository {

  DailyOrderBatch save(DailyOrderBatch batch);

  /** The settled batch for a bot's delivery day, if it has already been settled. The settle job
   *  uses presence here to stay idempotent (settle + notify exactly once per day). */
  Optional<DailyOrderBatch> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);

  /** The most recent batch still awaiting the owner's cook-or-cancel ruling. A pending decision
   *  always belongs to a day whose cutoff has passed — i.e. NOT the day currently accepting
   *  pledges — so the dashboard must look it up independently of the accepting-day status. */
  Optional<DailyOrderBatch> findLatestDecisionPendingByBotId(BotId botId);
}
