package com.expressai.application.service;

import com.expressai.application.port.in.GetBatchPreorderStatusUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.exception.BotNotFoundException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class GetBatchPreorderStatusService implements GetBatchPreorderStatusUseCase {

  private final BotRepository bots;
  private final DailyOrderPledgeRepository pledges;
  private final DailyManualOrderRepository manualOrders;
  private final DailyOrderBatchRepository batches;
  private final Clock clock;
  private final ZoneId defaultZone;

  public GetBatchPreorderStatusService(
      BotRepository bots,
      DailyOrderPledgeRepository pledges,
      DailyManualOrderRepository manualOrders,
      DailyOrderBatchRepository batches,
      Clock clock,
      ZoneId defaultZone) {
    this.bots = Objects.requireNonNull(bots);
    this.pledges = Objects.requireNonNull(pledges);
    this.manualOrders = Objects.requireNonNull(manualOrders);
    this.batches = Objects.requireNonNull(batches);
    this.clock = Objects.requireNonNull(clock);
    this.defaultZone = Objects.requireNonNull(defaultZone);
  }

  @Override
  public Status get(Command command) {
    Bot bot = bots.findById(command.botId())
        .orElseThrow(() -> new BotNotFoundException(command.botId()));
    bot.assertOwnedBy(command.requesterId());

    LocalDate date = BatchServiceDates.accepting(bot, clock.now(), defaultZone);
    // Pay-first bots: the dashboard shows the figure the kitchen decision is made on — paid
    // rations — not the pledged-but-unpaid wishlist.
    int total = (bot.batchPrepayEnabled()
            ? pledges.sumPaidRationsByBotIdAndServiceDate(bot.id(), date)
            : pledges.sumRationsByBotIdAndServiceDate(bot.id(), date))
        + manualOrders.sumRationsByBotIdAndServiceDate(bot.id(), date);
    int pledgeCount = pledges.findByBotIdAndServiceDate(bot.id(), date).size();
    int min = bot.batchMinRations();
    var batch = batches.findByBotIdAndServiceDate(bot.id(), date);
    // A pending cook-or-cancel decision always belongs to an already-settled day, never to the
    // accepting day above — look it up independently or the dashboard will never see it.
    var pendingDecision = batches.findLatestDecisionPendingByBotId(bot.id());
    return new Status(
        date, total, pledgeCount, min, total >= min, batch.isPresent(),
        pendingDecision.isPresent(),
        pendingDecision.map(b -> b.serviceDate()).orElse(null));
  }
}
