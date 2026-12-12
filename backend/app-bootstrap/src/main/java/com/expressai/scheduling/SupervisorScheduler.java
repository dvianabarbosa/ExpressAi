package com.expressai.scheduling;

import com.expressai.application.port.in.SupervisorUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute supervisor tick; does nothing unless {@code expressai.supervisor.enabled}. Single
 *  instance only: a second replica would email and wake twice. */
@Component
public class SupervisorScheduler {

  private static final Logger log = LoggerFactory.getLogger(SupervisorScheduler.class);

  private final SupervisorUseCase supervisor;

  public SupervisorScheduler(SupervisorUseCase supervisor) {
    this.supervisor = supervisor;
  }

  @Scheduled(cron = "${expressai.supervisor.tick-cron:0 * * * * *}")
  public void tick() {
    try {
      supervisor.tick();
    } catch (RuntimeException ex) {
      log.error("[supervisor] tick failed", ex);
    }
  }
}
