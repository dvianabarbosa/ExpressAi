package com.expressai.application.spend;

import com.expressai.application.port.out.Clock;
import com.expressai.application.port.out.UsageEventRepository;
import com.expressai.application.port.out.UsageMeter;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Prices a {@link UsageRecord}, attributes it to the thread's {@link SpendAttribution} bot and
 *  appends it to the ledger. Swallows every failure (spec 2026-09-25-account-spend-monitor §4). */
public final class MeterUsageService implements UsageMeter {

  private static final Logger log = System.getLogger(MeterUsageService.class.getName());

  private final UsageEventRepository events;
  private final SpendPricing pricing;
  private final Clock clock;
  private final SpendGuard guard;
  private final Set<String> warnedModels = ConcurrentHashMap.newKeySet();

  public MeterUsageService(UsageEventRepository events, SpendPricing pricing, Clock clock) {
    this(events, pricing, clock, SpendGuard.OPEN);
  }

  public MeterUsageService(UsageEventRepository events, SpendPricing pricing, Clock clock,
      SpendGuard guard) {
    this.events = Objects.requireNonNull(events, "events");
    this.pricing = Objects.requireNonNull(pricing, "pricing");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.guard = Objects.requireNonNull(guard, "guard");
  }

  @Override
  public void admit() {
    guard.admitCurrent();
  }

  @Override
  public void record(UsageRecord usage) {
    try {
      OptionalLong cost = pricing.costMicros(usage);
      if (cost.isEmpty() && warnedModels.add(usage.model())) {
        log.log(Level.WARNING, "[spend] no price for model " + usage.model()
            + " — its calls are recorded at zero cost until expressai.spend.prices has it");
      }
      String botId = SpendAttribution.currentBotId().orElse(null);
      events.append(clock.now(), botId, usage, cost.orElse(0));
    } catch (RuntimeException ex) {
      log.log(Level.WARNING, "[spend] usage not recorded for " + usage.feature() + "/"
          + usage.model() + ": " + ex.getMessage());
    }
  }
}
