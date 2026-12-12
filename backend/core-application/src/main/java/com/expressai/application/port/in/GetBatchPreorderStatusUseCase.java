package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.LocalDate;
import java.util.Objects;

/** Owner-facing read of the current batch pre-order tally — what the dashboard shows so the cook
 *  can decide whether the kitchen opens. Reports the day new pledges currently count toward (the
 *  same day, and same count, a tapping customer sees), so the two views never disagree. */
public interface GetBatchPreorderStatusUseCase {

  Status get(Command command);

  record Command(UserId requesterId, BotId botId) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
    }
  }

  /** @param serviceDate     bot-local delivery day this tally is for
   *  @param totalRations    rations counting so far (PAID rations on pay-first bots)
   *  @param pledgeCount     distinct customers who have pledged
   *  @param minRations      threshold that opens the kitchen
   *  @param kitchenOpen     whether {@code totalRations >= minRations} right now
   *  @param settled         whether this day has already been settled (cutoff passed)
   *  @param decisionPending a pay-first day missed the minimum WITH paid orders — the owner must
   *                         rule cook-or-cancel (DecideDailyBatch) before customers hear the
   *                         outcome. NOTE: that day is {@code decisionDate}, NOT
   *                         {@code serviceDate} — once the cutoff passes, the accepting day has
   *                         already moved on
   *  @param decisionDate    the day awaiting the ruling (null when none) — the decision endpoint
   *                         must be called with THIS date */
  record Status(
      LocalDate serviceDate,
      int totalRations,
      int pledgeCount,
      int minRations,
      boolean kitchenOpen,
      boolean settled,
      boolean decisionPending,
      LocalDate decisionDate) {}
}
