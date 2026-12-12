package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.ManageDailyManualOrdersUseCase.AddCommand;
import com.expressai.application.port.in.ManageDailyManualOrdersUseCase.DeleteCommand;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DailyManualOrderRepository;
import com.expressai.application.port.out.IdGenerator;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.DailyManualOrder;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.DailyManualOrderId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageDailyManualOrdersServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
  // 08:31 Madrid, before a 10:00 cutoff ⇒ accepting day is today (the 2nd).
  private static final Instant NOW = Instant.parse("2026-06-02T06:31:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-02");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private DailyManualOrderRepository manualOrders;
  private ManageDailyManualOrdersService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    manualOrders = mock(DailyManualOrderRepository.class);
    AtomicInteger seq = new AtomicInteger();
    IdGenerator ids = () -> "mo_" + seq.incrementAndGet();
    Clock clock = () -> NOW;
    when(manualOrders.save(any())).thenAnswer(i -> i.getArgument(0));
    service = new ManageDailyManualOrdersService(bots, manualOrders, ids, clock, ZONE);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    return bot;
  }

  @Test
  void addRecordsOrderForCurrentServiceDate() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    service.add(new AddCommand(OWNER, BOT_ID, 3, "Juan (en persona)"));

    ArgumentCaptor<DailyManualOrder> saved = ArgumentCaptor.forClass(DailyManualOrder.class);
    verify(manualOrders).save(saved.capture());
    assertThat(saved.getValue().rations()).isEqualTo(3);
    assertThat(saved.getValue().serviceDate()).isEqualTo(TODAY);
    assertThat(saved.getValue().note()).contains("Juan (en persona)");
  }

  @Test
  void addRejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    assertThatThrownBy(() -> service.add(new AddCommand(UserId.of("intruder"), BOT_ID, 2, null)))
        .isInstanceOf(BotOwnershipException.class);
    verify(manualOrders, never()).save(any());
  }

  @Test
  void deleteOnlyRemovesOrderBelongingToThisBot() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    DailyManualOrder otherBots = DailyManualOrder.create(
        DailyManualOrderId.of("mo_x"), BotId.of("b_other"), TODAY, 2, null, NOW);
    when(manualOrders.findById(DailyManualOrderId.of("mo_x"))).thenReturn(Optional.of(otherBots));

    service.delete(new DeleteCommand(OWNER, BOT_ID, DailyManualOrderId.of("mo_x")));

    verify(manualOrders, never()).deleteById(any());
  }
}
