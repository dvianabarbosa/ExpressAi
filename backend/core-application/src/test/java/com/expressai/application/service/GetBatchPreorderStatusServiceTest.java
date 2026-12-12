package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GetBatchPreorderStatusUseCase.Command;
import com.expressai.application.port.in.GetBatchPreorderStatusUseCase.Status;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.DailyOrderBatchRepository;
import com.expressai.application.port.out.DailyOrderPledgeRepository;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.entity.DailyOrderPledge;
import com.expressai.domain.exception.BotOwnershipException;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.ConversationId;
import com.expressai.domain.id.DailyOrderPledgeId;
import com.expressai.domain.id.UserId;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetBatchPreorderStatusServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
  // 08:31 Madrid (UTC+2), before a 10:00 cutoff ⇒ accepting day is today (the 2nd).
  private static final Instant NOW = Instant.parse("2026-06-02T06:31:00Z");
  private static final LocalDate TODAY = LocalDate.parse("2026-06-02");
  private static final BotId BOT_ID = BotId.of("b_1");
  private static final UserId OWNER = UserId.of("u_1");

  private BotRepository bots;
  private DailyOrderPledgeRepository pledges;
  private DailyOrderBatchRepository batches;
  private GetBatchPreorderStatusService service;

  @BeforeEach
  void setUp() {
    bots = mock(BotRepository.class);
    pledges = mock(DailyOrderPledgeRepository.class);
    batches = mock(DailyOrderBatchRepository.class);
    Clock clock = () -> NOW;
    service = new GetBatchPreorderStatusService(
        bots, pledges, mock(com.expressai.application.port.out.DailyManualOrderRepository.class),
        batches, clock, ZONE);
  }

  private Bot bot() {
    Bot bot = Bot.create(BOT_ID, OWNER, "Casa Ejemplo", "friendly", NOW);
    bot.configureOrderCutoff(true, 10, 0, "Europe/Madrid", NOW);
    bot.configureBatchPreorder(true, 10, NOW);
    return bot;
  }

  private DailyOrderPledge pledge(String id, int qty) {
    return DailyOrderPledge.create(
        DailyOrderPledgeId.of(id), BOT_ID, ConversationId.of("c_" + id), TODAY, qty, NOW);
  }

  @Test
  void reportsLiveTallyForTheAcceptingDay() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(pledges.sumRationsByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY))).thenReturn(7);
    when(pledges.findByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY)))
        .thenReturn(List.of(pledge("a", 2), pledge("b", 2), pledge("c", 3)));
    when(batches.findByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY))).thenReturn(Optional.empty());

    Status status = service.get(new Command(OWNER, BOT_ID));

    assertThat(status.serviceDate()).isEqualTo(TODAY);
    assertThat(status.totalRations()).isEqualTo(7);
    assertThat(status.pledgeCount()).isEqualTo(3);
    assertThat(status.minRations()).isEqualTo(10);
    assertThat(status.kitchenOpen()).isFalse();
    assertThat(status.settled()).isFalse();
  }

  @Test
  void kitchenOpenWhenTotalReachesMinimum() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));
    when(pledges.sumRationsByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY))).thenReturn(10);
    when(pledges.findByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY)))
        .thenReturn(List.of(pledge("a", 10)));
    when(batches.findByBotIdAndServiceDate(eq(BOT_ID), eq(TODAY))).thenReturn(Optional.empty());

    Status status = service.get(new Command(OWNER, BOT_ID));

    assertThat(status.kitchenOpen()).isTrue();
  }

  @Test
  void pendingDecisionOnTheJustClosedDaySurfacesAfterCutoff() {
    // 10:05 Madrid — past the 10:00 cutoff, so the accepting day is TOMORROW. The decision,
    // however, belongs to TODAY's just-settled batch: the status must surface it anyway
    // (the prod bug: the owner saw no decision panel at 10:05 with a pending batch).
    Instant afterCutoff = Instant.parse("2026-06-02T08:05:00Z");
    LocalDate tomorrow = TODAY.plusDays(1);
    Clock clock = () -> afterCutoff;
    service = new GetBatchPreorderStatusService(
        bots, pledges, mock(com.expressai.application.port.out.DailyManualOrderRepository.class),
        batches, clock, ZONE);
    Bot bot = bot();
    bot.configureBatchPrepay(true, 1000L, 200L, afterCutoff);
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot));
    when(pledges.sumPaidRationsByBotIdAndServiceDate(eq(BOT_ID), eq(tomorrow))).thenReturn(0);
    when(pledges.findByBotIdAndServiceDate(eq(BOT_ID), eq(tomorrow))).thenReturn(List.of());
    when(batches.findByBotIdAndServiceDate(eq(BOT_ID), eq(tomorrow)))
        .thenReturn(Optional.empty());
    when(batches.findLatestDecisionPendingByBotId(BOT_ID)).thenReturn(Optional.of(
        com.expressai.domain.entity.DailyOrderBatch.settlePendingDecision(
            com.expressai.domain.id.DailyOrderBatchId.of("ba_1"), BOT_ID, TODAY, 2, 10,
            afterCutoff)));

    Status status = service.get(new Command(OWNER, BOT_ID));

    assertThat(status.serviceDate()).isEqualTo(tomorrow);
    assertThat(status.decisionPending()).isTrue();
    assertThat(status.decisionDate()).isEqualTo(TODAY);
  }

  @Test
  void rejectsNonOwner() {
    when(bots.findById(BOT_ID)).thenReturn(Optional.of(bot()));

    assertThatThrownBy(() -> service.get(new Command(UserId.of("intruder"), BOT_ID)))
        .isInstanceOf(BotOwnershipException.class);
  }
}
