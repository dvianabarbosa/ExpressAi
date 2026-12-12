package com.expressai.application.port.out;

import com.expressai.domain.entity.DailyManualOrder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyManualOrderId;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DailyManualOrderRepository {

  DailyManualOrder save(DailyManualOrder order);

  Optional<DailyManualOrder> findById(DailyManualOrderId id);

  /** All offline orders for a bot's delivery day (newest first), for the owner dashboard. */
  List<DailyManualOrder> findByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);

  /** Total offline rations for a bot's delivery day — added to the pledge sum for the effective
   *  batch total. Returns 0 when none. */
  int sumRationsByBotIdAndServiceDate(BotId botId, LocalDate serviceDate);

  void deleteById(DailyManualOrderId id);
}
