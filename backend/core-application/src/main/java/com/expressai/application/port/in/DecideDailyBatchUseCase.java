package com.expressai.application.port.in;

import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.LocalDate;
import java.util.Objects;

/** The owner's verdict on a pay-first batch day that missed the minimum but holds PAID orders
 *  (settled as decision-pending — see SettleDailyBatches): {@code cook=true} opens the kitchen
 *  below the minimum and keeps the money; {@code cook=false} cancels the day, refunds every
 *  completed prepayment via Stripe, and tells the customers. Customers receive their outcome
 *  message only here — never before the decision. */
public interface DecideDailyBatchUseCase {

  Result decide(Command command);

  record Command(UserId requesterId, BotId botId, LocalDate serviceDate, boolean cook) {

    public Command {
      Objects.requireNonNull(requesterId, "requesterId");
      Objects.requireNonNull(botId, "botId");
      Objects.requireNonNull(serviceDate, "serviceDate");
    }
  }

  /** @param cooked          the recorded verdict
   *  @param notified        pledgers messaged with the outcome
   *  @param refundsIssued   Stripe refunds successfully created (cancel only)
   *  @param refundsFailed   refunds that errored — the owner must resolve these in Stripe */
  record Result(boolean cooked, int notified, int refundsIssued, int refundsFailed) {}
}
