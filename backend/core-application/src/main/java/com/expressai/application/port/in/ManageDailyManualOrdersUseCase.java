package com.expressai.application.port.in;

import com.expressai.domain.entity.DailyManualOrder;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyManualOrderId;
import com.expressai.domain.id.UserId;
import java.util.List;
import java.util.Objects;

/** Owner management of offline (in-person/phone) orders that count toward the day's batch. All
 *  operations are scoped to the bot's current "accepting" delivery day (today, or tomorrow once the
 *  cutoff has passed) — the same day customers are pledging for — so an added order immediately
 *  pulls the live {@code X/N} tally toward the minimum. */
public interface ManageDailyManualOrdersUseCase {

  DailyManualOrder add(AddCommand command);

  List<DailyManualOrder> listForCurrentDay(ListCommand command);

  void delete(DeleteCommand command);

  record AddCommand(UserId requesterId, BotId botId, int rations, String note) {
    public AddCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  record ListCommand(UserId requesterId, BotId botId) {
    public ListCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  record DeleteCommand(UserId requesterId, BotId botId, DailyManualOrderId orderId) {
    public DeleteCommand {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(orderId, "orderId");
    }
  }
}
