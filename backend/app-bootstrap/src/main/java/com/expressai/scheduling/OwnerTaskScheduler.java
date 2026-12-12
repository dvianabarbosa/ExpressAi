package com.expressai.scheduling;

import com.expressai.application.port.in.OwnerTaskUseCase;
import com.expressai.application.port.out.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute tick for owner background tasks (spec 2026-09-09-owner-background-tasks-design):
 *  re-submits QUEUED rows the executor rejected or a restart orphaned, and fails RUNNING rows
 *  whose heartbeat went stale, telling the owner instead of leaving them silent. Same
 *  single-node caveat as {@link OwnerAlertScheduler}: this does NOT coordinate across instances
 *  and it sends WhatsApp messages, so a second replica means a task claimed twice and duplicate
 *  reports. Swap in ShedLock before raising {@code scale} above 1. */
@Component
public class OwnerTaskScheduler {

  private static final Logger log = LoggerFactory.getLogger(OwnerTaskScheduler.class);

  private final OwnerTaskUseCase tasks;
  private final Clock clock;

  public OwnerTaskScheduler(OwnerTaskUseCase tasks, Clock clock) {
    this.tasks = tasks;
    this.clock = clock;
  }

  @Scheduled(cron = "${expressai.owner-tasks.tick-cron:0 * * * * *}")
  public void tick() {
    try {
      OwnerTaskUseCase.Tick result = tasks.resubmitAndSweep(clock.now());
      if (result.resubmitted() > 0 || result.swept() > 0) {
        log.info("owner-tasks tick: resubmitted={} swept={}", result.resubmitted(),
            result.swept());
      }
    } catch (RuntimeException ex) {
      log.error("owner-tasks tick failed", ex);
    }
  }
}
