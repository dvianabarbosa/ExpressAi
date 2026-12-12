package com.expressai.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.expressai.application.port.in.GetBotMetricsUseCase;
import com.expressai.application.port.in.GetBotMetricsUseCase.BotMetrics;
import com.expressai.application.port.out.BotMetricsRepository;
import com.expressai.application.port.out.BotMetricsRepository.WindowStats;
import com.expressai.application.port.out.BotRepository;
import com.expressai.application.port.out.Clock;
import com.expressai.domain.entity.Bot;
import com.expressai.domain.id.BotId;
import com.expressai.domain.id.UserId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetBotMetricsServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-17T09:00:00Z");
  private static final Instant WINDOW_START = NOW.minus(Duration.ofDays(7));
  private static final Instant PREVIOUS_START = NOW.minus(Duration.ofDays(14));
  private static final UserId OWNER = UserId.of("owner-1");
  private static final BotId BOT_A = BotId.of("bot-a");
  private static final BotId BOT_B = BotId.of("bot-b");

  @Mock private BotRepository bots;
  @Mock private BotMetricsRepository metrics;
  @Mock private Clock clock;

  private GetBotMetricsUseCase service;

  @BeforeEach
  void setUp() {
    service = new GetBotMetricsService(bots, metrics, clock);
  }

  private Bot bot(BotId id) {
    return Bot.create(id, OWNER, "Bot " + id.value(), "personality", NOW.minusSeconds(86400));
  }

  @Test
  void computesCountsRatesAndDeltas() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(OWNER)).thenReturn(List.of(bot(BOT_A)));
    when(metrics.windowStats(List.of(BOT_A), WINDOW_START, NOW))
        .thenReturn(List.of(new WindowStats(BOT_A, 6, 20, 5)));
    when(metrics.windowStats(List.of(BOT_A), PREVIOUS_START, WINDOW_START))
        .thenReturn(List.of(new WindowStats(BOT_A, 4, 16, 8)));

    BotMetrics m = service.forOwner(OWNER).getFirst();

    assertThat(m.newCustomers()).isEqualTo(6);
    assertThat(m.newCustomersChangePct()).isEqualTo(50.0, within(0.001));
    assertThat(m.activeCustomers()).isEqualTo(20);
    assertThat(m.activeCustomersChangePct()).isEqualTo(25.0, within(0.001));
    assertThat(m.botHandledPct()).isEqualTo(75.0, within(0.001)); // (20-5)/20
    assertThat(m.botHandledChangePts()).isEqualTo(25.0, within(0.001)); // 75 - 50
  }

  @Test
  void nullDeltasWithoutBaseline() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(OWNER)).thenReturn(List.of(bot(BOT_A)));
    when(metrics.windowStats(List.of(BOT_A), WINDOW_START, NOW))
        .thenReturn(List.of(new WindowStats(BOT_A, 3, 5, 1)));
    when(metrics.windowStats(List.of(BOT_A), PREVIOUS_START, WINDOW_START))
        .thenReturn(List.of());

    BotMetrics m = service.forOwner(OWNER).getFirst();

    assertThat(m.newCustomersChangePct()).isNull();
    assertThat(m.activeCustomersChangePct()).isNull();
    assertThat(m.botHandledPct()).isEqualTo(80.0, within(0.001));
    assertThat(m.botHandledChangePts()).isNull();
  }

  @Test
  void zeroFillsBotsWithoutActivity() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(OWNER)).thenReturn(List.of(bot(BOT_A), bot(BOT_B)));
    when(metrics.windowStats(anyList(), any(), any())).thenReturn(List.of());

    List<BotMetrics> result = service.forOwner(OWNER);

    assertThat(result).hasSize(2);
    BotMetrics m = result.getFirst();
    assertThat(m.newCustomers()).isZero();
    assertThat(m.activeCustomers()).isZero();
    assertThat(m.botHandledPct()).isNull();
    assertThat(m.botHandledChangePts()).isNull();
  }

  @Test
  void clampsHandledRateWhenHumanTouchedExceedsActive() {
    // Owner pinged customers who never wrote back this window: human > active.
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(OWNER)).thenReturn(List.of(bot(BOT_A)));
    when(metrics.windowStats(List.of(BOT_A), WINDOW_START, NOW))
        .thenReturn(List.of(new WindowStats(BOT_A, 0, 2, 5)));
    when(metrics.windowStats(List.of(BOT_A), PREVIOUS_START, WINDOW_START))
        .thenReturn(List.of());

    assertThat(service.forOwner(OWNER).getFirst().botHandledPct()).isEqualTo(0.0);
  }

  @Test
  void skipsQueriesWhenOwnerHasNoBots() {
    when(bots.findByOwner(OWNER)).thenReturn(List.of());

    assertThat(service.forOwner(OWNER)).isEmpty();
    verify(metrics, never()).windowStats(anyList(), any(), any());
  }

  /** Spec 2026-09-05 v2 §4: the paused count rides the same aggregate, zero when the bot is
   *  absent from the grouped result. */
  @Test
  void carriesThePausedCountPerBotZeroWhenAbsent() {
    when(clock.now()).thenReturn(NOW);
    when(bots.findByOwner(OWNER)).thenReturn(List.of(bot(BOT_A), bot(BOT_B)));
    when(metrics.windowStats(anyList(), any(), any())).thenReturn(List.of());
    when(metrics.pausedConversations(List.of(BOT_A, BOT_B))).thenReturn(java.util.Map.of(BOT_A, 2L));

    List<BotMetrics> all = service.forOwner(OWNER);

    assertThat(all).extracting(BotMetrics::botId, BotMetrics::pausedConversations)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(BOT_A, 2L),
            org.assertj.core.groups.Tuple.tuple(BOT_B, 0L));
  }
}
