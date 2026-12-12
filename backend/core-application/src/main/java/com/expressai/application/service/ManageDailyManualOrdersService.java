package com.expressai.application.service;

import com.expressai.application.port.in.ManageDailyManualOrdersUseCase;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.DailyManualOrder;
import com.expressai.domain.exception.BotNotFoundException;
import com.expressai.domain.id.DailyManualOrderId;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public final class ManageDailyManualOrdersService implements ManageDailyManualOrdersUseCase {

  private final BotRepository bots;
  private final DailyManualOrderRepository manualOrders;
  private final IdGenerator ids;
  private final Clock clock;
  private final ZoneId defaultZone;

  public ManageDailyManualOrdersService(
      BotRepository bots,
      DailyManualOrderRepository manualOrders,
      IdGenerator ids,
      Clock clock,
      ZoneId defaultZone) {
    this.bots = Objects.requireNonNull(bots);
    this.manualOrders = Objects.requireNonNull(manualOrders);
    this.ids = Objects.requireNonNull(ids);
    this.clock = Objects.requireNonNull(clock);
    this.defaultZone = Objects.requireNonNull(defaultZone);
  }

  @Override
  public DailyManualOrder add(AddCommand command) {
    Bot bot = ownedBot(command.botId(), command.requesterId());
    if (command.rations() < 1) {
      throw new IllegalArgumentException("rations must be >= 1");
    }
    var now = clock.now();
    LocalDate serviceDate = BatchServiceDates.accepting(bot, now, defaultZone);
    DailyManualOrder order = DailyManualOrder.create(
        DailyManualOrderId.of(ids.newId()), bot.id(), serviceDate, command.rations(),
        command.note(), now);
    return manualOrders.save(order);
  }

  @Override
  public List<DailyManualOrder> listForCurrentDay(ListCommand command) {
    Bot bot = ownedBot(command.botId(), command.requesterId());
    LocalDate serviceDate = BatchServiceDates.accepting(bot, clock.now(), defaultZone);
    return manualOrders.findByBotIdAndServiceDate(bot.id(), serviceDate);
  }

  @Override
  public void delete(DeleteCommand command) {
    Bot bot = ownedBot(command.botId(), command.requesterId());
    // Only delete the order if it belongs to this owner's bot — never let one bot delete another's.
    manualOrders.findById(command.orderId())
        .filter(o -> o.botId().equals(bot.id()))
        .ifPresent(o -> manualOrders.deleteById(o.id()));
  }

  private Bot ownedBot(com.expressai.domain.id.BotId botId, com.expressai.domain.id.UserId userId) {
    Bot bot = bots.findById(botId).orElseThrow(() -> new BotNotFoundException(botId));
    bot.assertOwnedBy(userId);
    return bot;
  }
}
