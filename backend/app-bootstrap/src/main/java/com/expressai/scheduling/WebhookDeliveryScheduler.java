package com.expressai.scheduling;

import com.expressai.application.port.in.DispatchPendingWebhookDeliveriesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cron driver for the webhook outbox: every minute, sends due PENDING deliveries with their
 *  per-delivery retry backoff. The use case short-circuits when nothing is due.
 *
 *  <p>Single-node correctness: like {@link DailyReminderScheduler}, this does NOT coordinate
 *  across instances — with &gt;1 replica the claim-before-send guard prevents tight duplicate
 *  loops but concurrent ticks can still double-send; swap in ShedLock before scaling out. */
@Component
public class WebhookDeliveryScheduler {

  private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryScheduler.class);

  private final DispatchPendingWebhookDeliveriesUseCase dispatchPendingDeliveries;

  public WebhookDeliveryScheduler(
      DispatchPendingWebhookDeliveriesUseCase dispatchPendingDeliveries) {
    this.dispatchPendingDeliveries = dispatchPendingDeliveries;
  }

  @Scheduled(cron = "${expressai.webhooks.dispatch-cron:0 * * * * *}")
  public void tick() {
    try {
      DispatchPendingWebhookDeliveriesUseCase.Result result = dispatchPendingDeliveries.run();
      if (result.considered() > 0) {
        log.info("webhook-dispatch tick: considered={} delivered={} failed={}",
            result.considered(), result.delivered(), result.failed());
      }
    } catch (RuntimeException ex) {
      log.error("webhook-dispatch tick failed", ex);
    }
  }
}
