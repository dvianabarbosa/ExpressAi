package com.expressai.application.service;

import com.expressai.application.port.in.GetBotMetricsUseCase;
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
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public final class GetBotMetricsService implements GetBotMetricsUseCase {

  private static final Duration WINDOW = Duration.ofDays(7);

  private final BotRepository bots;
  private final BotMetricsRepository metrics;
  private final Clock clock;

  public GetBotMetricsService(BotRepository bots, BotMetricsRepository metrics, Clock clock) {
    this.bots = Objects.requireNonNull(bots, "bots");
    this.metrics = Objects.requireNonNull(metrics, "metrics");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public List<BotMetrics> forOwner(UserId ownerId) {
    List<BotId> botIds = bots.findByOwner(ownerId).stream().map(Bot::id).toList();
    if (botIds.isEmpty()) {
      return List.of();
    }

    Instant now = clock.now();
    Instant windowStart = now.minus(WINDOW);
    Instant previousStart = windowStart.minus(WINDOW);

    Map<BotId, WindowStats> current = byBot(metrics.windowStats(botIds, windowStart, now));
    Map<BotId, WindowStats> previous =
        byBot(metrics.windowStats(botIds, previousStart, windowStart));
    Map<BotId, Long> paused = metrics.pausedConversations(botIds);

    return botIds.stream()
        .map(id -> toMetrics(id, current.get(id), previous.get(id), paused.getOrDefault(id, 0L)))
        .toList();
  }

  private static Map<BotId, WindowStats> byBot(List<WindowStats> stats) {
    return stats.stream().collect(Collectors.toMap(WindowStats::botId, Function.identity()));
  }

  private static BotMetrics toMetrics(
      BotId botId, WindowStats current, WindowStats previous, long pausedConversations) {
    long newCustomers = current == null ? 0 : current.newConversations();
    long prevNewCustomers = previous == null ? 0 : previous.newConversations();
    long activeCustomers = current == null ? 0 : current.activeConversations();
    long prevActiveCustomers = previous == null ? 0 : previous.activeConversations();

    Double botHandled = handledPct(current);
    Double prevBotHandled = handledPct(previous);

    return new BotMetrics(
        botId,
        newCustomers,
        changePct(newCustomers, prevNewCustomers),
        activeCustomers,
        changePct(activeCustomers, prevActiveCustomers),
        botHandled,
        botHandled != null && prevBotHandled != null ? botHandled - prevBotHandled : null,
        pausedConversations);
  }

  /** Share of active conversations without a human reply. A human-touched conversation that had
   *  no customer message in the window (e.g. an owner-initiated ping) would otherwise push the
   *  count negative, hence the clamp. */
  private static Double handledPct(WindowStats stats) {
    if (stats == null || stats.activeConversations() == 0) {
      return null;
    }
    long handled =
        Math.max(0, stats.activeConversations() - stats.humanTouchedConversations());
    return handled * 100.0 / stats.activeConversations();
  }

  private static Double changePct(long current, long previous) {
    if (previous == 0) {
      return null;
    }
    return (current - previous) * 100.0 / previous;
  }
}
