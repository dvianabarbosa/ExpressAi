package com.expressai.scheduling;

import com.expressai.application.port.in.CheckWabaSubscriptionsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Checks shortly after startup and then every 15 minutes that our app is still subscribed to
 *  every WABA with a connected bot (see CheckWabaSubscriptionsService). Subscribing is idempotent
 *  on Meta's side, so a double run on two nodes is harmless. */
@Component
public class WabaSubscriptionScheduler {

  private static final Logger log = LoggerFactory.getLogger(WabaSubscriptionScheduler.class);

  private final CheckWabaSubscriptionsUseCase check;

  public WabaSubscriptionScheduler(CheckWabaSubscriptionsUseCase check) {
    this.check = check;
  }

  @Scheduled(
      initialDelayString = "${expressai.whatsapp.waba.subscription-check-initial-delay-ms:60000}",
      fixedDelayString = "${expressai.whatsapp.waba.subscription-check-interval-ms:900000}")
  public void tick() {
    try {
      CheckWabaSubscriptionsUseCase.Result result = check.run();
      if (result.resubscribed() > 0 || result.failed() > 0 || result.missingWaba() > 0) {
        log.warn("waba-subscription tick: checked={} resubscribed={} failed={} missingWaba={}",
            result.checked(), result.resubscribed(), result.failed(), result.missingWaba());
      }
    } catch (RuntimeException ex) {
      log.error("waba-subscription tick failed", ex);
    }
  }
}
